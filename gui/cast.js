// Plays a video on a TV with Chromecast: finds the devices of the home network,
// and controls one of them. Both protocols are Google's: mDNS to find them, then
// JSON messages, each in a small protobuf envelope, over TLS.
"use strict";
const dgram = require("node:dgram");
const { EventEmitter } = require("node:events");
const os = require("node:os");
const tls = require("node:tls");

// --- Finding the devices -----------------------------------------------------
const SERVICE = "_googlecast._tcp.local";
const MDNS = { address: "224.0.0.251", port: 5353 };
const TYPES = { A: 1, PTR: 12, TXT: 16, SRV: 33 };

function question() {
  const labels = SERVICE.split(".").map((label) => Buffer.concat([Buffer.from([label.length]), Buffer.from(label)]));
  const header = Buffer.from([0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0]); // one question
  return Buffer.concat([header, ...labels, Buffer.from([0, 0, TYPES.PTR, 0, 1])]);
}

// A name of a DNS message, and where it ends. Names can point to earlier ones.
function readName(message, start) {
  const labels = [];
  let at = start;
  let end = null;
  for (let jumps = 0; jumps < 20;) {
    const length = message.readUInt8(at);
    if (length >= 0xc0) {
      end ??= at + 2;
      at = message.readUInt16BE(at) & 0x3fff;
      jumps++;
    } else if (length === 0) {
      return { name: labels.join("."), end: end ?? at + 1 };
    } else {
      labels.push(message.toString("utf8", at + 1, at + 1 + length));
      at += 1 + length;
    }
  }
  throw new Error("Endless name");
}

function readRecords(message) {
  let at = 12;
  for (let i = message.readUInt16BE(4); i > 0; i--) at = readName(message, at).end + 4;
  const records = [];
  for (let i = message.readUInt16BE(6) + message.readUInt16BE(8) + message.readUInt16BE(10); i > 0; i--) {
    const { name, end } = readName(message, at);
    const type = message.readUInt16BE(end);
    const from = end + 10;
    const to = from + message.readUInt16BE(end + 8);
    const record = { name, type };
    if (type === TYPES.A) record.address = [...message.subarray(from, to)].join(".");
    if (type === TYPES.SRV) Object.assign(record, { port: message.readUInt16BE(from + 4), target: readName(message, from + 6).name });
    if (type === TYPES.TXT) {
      record.values = {};
      for (let i2 = from; i2 < to; i2 += 1 + message[i2]) {
        const [, key, value] = /^([^=]+)=(.*)$/s.exec(message.toString("utf8", i2 + 1, i2 + 1 + message[i2])) || [];
        if (key) record.values[key] = value;
      }
    }
    records.push(record);
    at = to;
  }
  return records;
}

// The device that a message describes: { id, name, host, port }, or null
function readDevice(message, sender) {
  const records = readRecords(message);
  const service = records.find(({ name, type }) => type === TYPES.SRV && name.endsWith(SERVICE));
  const text = records.find(({ name, type }) => type === TYPES.TXT && name.endsWith(SERVICE));
  if (!service || !text) return null;
  const { id, fn, ca } = text.values;
  if (!(Number(ca) & 1)) return null; // only plays sound
  return { id: id || service.name, name: fn || service.name.split(".")[0], host: sender, port: service.port };
}

const localAddresses = () => Object.values(os.networkInterfaces()).flat()
  .filter(({ family, internal }) => family === "IPv4" && !internal).map(({ address }) => address);

// Ask every network for a few seconds. Resolves to the devices that answered.
function findDevices(seconds = 3) {
  return new Promise((resolve) => {
    const found = new Map();
    const timers = [];
    const sockets = localAddresses().map((address) => {
      const socket = dgram.createSocket("udp4");
      const ask = () => socket.send(question(), MDNS.port, MDNS.address, () => {});
      socket.on("error", () => {}); // a network without multicast
      socket.on("message", (message, { address: sender }) => {
        try {
          const device = readDevice(message, sender);
          if (device) found.set(device.id, device);
        } catch {
          // not an answer that we can read
        }
      });
      socket.bind(0, address, () => {
        try {
          socket.setMulticastInterface(address);
        } catch {
          return; // a network without multicast
        }
        ask();
        timers.push(setTimeout(ask, 1000));
      });
      return socket;
    });
    setTimeout(() => {
      timers.forEach(clearTimeout);
      for (const socket of sockets) socket.close();
      resolve([...found.values()].sort((a, b) => a.name.localeCompare(b.name)));
    }, seconds * 1000);
  });
}

// --- Controlling one ---------------------------------------------------------
const NAMESPACE = "urn:x-cast:com.google.cast.";
const RECEIVER = "receiver-0";
const MEDIA_PLAYER = "CC1AD845"; // Google's own player, on every device
const HEARTBEAT = 5000; // ms
const SILENCE = 20000; // ms without an answer: the device is gone
const ANSWER_TIMEOUT = 15000; // ms

function varint(value) {
  const bytes = [];
  for (let rest = value; ; rest >>>= 7) {
    if (rest < 128) return Buffer.from([...bytes, rest]);
    bytes.push((rest & 127) | 128);
  }
}

// Fields: 1 version, 2 source, 3 destination, 4 namespace, 5 type of content, 6 content
function encode(source, destination, namespace, content) {
  const text = (field, value) => {
    const bytes = Buffer.from(value);
    return Buffer.concat([Buffer.from([(field << 3) | 2]), varint(bytes.length), bytes]);
  };
  const body = Buffer.concat([
    Buffer.from([1 << 3, 0]), text(2, source), text(3, destination), text(4, namespace), Buffer.from([5 << 3, 0]), text(6, content),
  ]);
  const size = Buffer.alloc(4);
  size.writeUInt32BE(body.length);
  return Buffer.concat([size, body]);
}

function decode(body) {
  const fields = {};
  let at = 0;
  const number = () => {
    let value = 0;
    for (let shift = 0; ; shift += 7) {
      const byte = body[at++];
      value += (byte & 127) * 2 ** shift;
      if (!(byte & 128)) return value;
    }
  };
  while (at < body.length) {
    const key = number();
    if ((key & 7) === 0) {
      number();
    } else {
      const length = number();
      fields[key >> 3] = body.toString("utf8", at, at + length);
      at += length;
    }
  }
  return { source: fields[2], namespace: fields[4], content: fields[6] };
}

// Events: "status" { state, reason, position, length } and "volume" { level, isMuted }
// as they change, then "end" { error, reason } once, when the TV is no longer ours
class CastSession extends EventEmitter {
  constructor(device) {
    super();
    this.device = device;
    this.waiting = new Map(); // by the number of the request
    this.lastRequest = 0;
    this.app = null; // our player on the TV: { transportId, sessionId }
    this.media = null; // the number of the video there
    this.replaced = 0; // the number of the last one before it
    this.isOver = false;
  }

  // Start the player on the TV. Resolves to our address, as the TV sees it.
  async open() {
    await new Promise((resolve, reject) => {
      // The devices make their own certificates: there is no authority to check
      this.socket = tls.connect({ host: this.device.host, port: this.device.port, rejectUnauthorized: false }, resolve);
      this.socket.setTimeout(ANSWER_TIMEOUT, () => this.end(new Error("The TV does not answer")));
      this.socket.on("error", (err) => { reject(err); this.end(err); });
      this.socket.on("close", () => { reject(new Error("The TV closed the connection")); this.end(new Error("The TV closed the connection")); });
    });
    this.socket.setTimeout(SILENCE);
    let received = Buffer.alloc(0);
    this.socket.on("data", (data) => {
      received = Buffer.concat([received, data]);
      while (received.length >= 4 && received.length >= 4 + received.readUInt32BE(0)) {
        const size = received.readUInt32BE(0);
        const message = decode(received.subarray(4, 4 + size));
        received = received.subarray(4 + size);
        this.receive(message);
      }
    });
    this.send(RECEIVER, "tp.connection", { type: "CONNECT" });
    this.heart = setInterval(() => this.send(RECEIVER, "tp.heartbeat", { type: "PING" }), HEARTBEAT);
    const { status } = await this.ask(RECEIVER, "receiver", { type: "LAUNCH", appId: MEDIA_PLAYER });
    this.app = (status.applications || []).find(({ appId }) => appId === MEDIA_PLAYER);
    if (!this.app) throw new Error("The TV did not start its player");
    this.send(this.app.transportId, "tp.connection", { type: "CONNECT" });
    return this.socket.localAddress;
  }

  send(destination, namespace, content) {
    if (!this.isOver) this.socket.write(encode("sender-0", destination, NAMESPACE + namespace, JSON.stringify(content)));
  }

  // Resolves to the answer
  ask(destination, namespace, content) {
    const requestId = ++this.lastRequest;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.waiting.delete(requestId);
        reject(new Error(`No answer to ${content.type}`));
      }, ANSWER_TIMEOUT);
      this.waiting.set(requestId, { resolve, reject, timer });
      this.send(destination, namespace, { ...content, requestId });
    });
  }

  receive({ source, content }) {
    let message;
    try {
      message = JSON.parse(content);
    } catch {
      return;
    }
    const { type, requestId, status, reason, detailedErrorCode } = message;
    if (type === "PING") this.send(source, "tp.heartbeat", { type: "PONG" });
    if (type === "CLOSE" && this.app && source === this.app.transportId) this.end(null, "its player closed");
    if (type === "RECEIVER_STATUS") this.receiverStatus(status);
    if (type === "MEDIA_STATUS") this.mediaStatus(status);
    const request = this.waiting.get(requestId);
    if (!request) return;
    clearTimeout(request.timer);
    this.waiting.delete(requestId);
    if (/_FAILED|_CANCELLED|INVALID|ERROR/.test(type)) request.reject(new Error([type, reason, detailedErrorCode].filter(Boolean).join(" ")));
    else request.resolve(message);
  }

  receiverStatus({ applications = [], volume }) {
    if (volume) this.emit("volume", { level: volume.level, isMuted: volume.muted });
    // Someone plays something else on the TV, or stopped it with its remote
    if (this.app && !applications.some(({ sessionId }) => sessionId === this.app.sessionId)) {
      this.end(null, `now showing ${applications.map(({ displayName }) => displayName).join(", ") || "nothing"}`);
    }
  }

  mediaStatus([status]) {
    if (!status || status.mediaSessionId <= this.replaced) return;
    this.media = status.mediaSessionId;
    if (status.media && status.media.duration) this.length = status.media.duration;
    if (status.media && status.media.tracks) {
      this.sounds = status.media.tracks.filter(({ type }) => type === "AUDIO").map(({ trackId }) => trackId);
    }
    this.emit("status", {
      state: status.playerState, reason: status.idleReason, position: status.currentTime, length: this.length || 0,
    });
  }

  // `subtitles` are { name, language, url }, and `subtitle` the index of the one shown, or -1.
  // The pieces of the video are fragmented MP4 files or, without `isMp4`, MPEG-TS ones.
  load({ url, title, position, subtitles, subtitle, isPaused, isMp4 }) {
    this.replaced = this.media || 0;
    this.media = null;
    this.length = 0;
    this.sounds = []; // the numbers of its sound tracks
    return this.ask(this.app.transportId, "media", {
      type: "LOAD",
      autoplay: !isPaused,
      currentTime: position,
      activeTrackIds: subtitle < 0 ? [] : [subtitle + 1],
      media: {
        contentId: url,
        contentType: "application/x-mpegurl",
        streamType: "BUFFERED",
        hlsSegmentFormat: isMp4 ? "fmp4" : "ts",
        hlsVideoSegmentFormat: isMp4 ? "fmp4" : "mpeg2_ts",
        metadata: { metadataType: 0, title },
        tracks: subtitles.map((track, i) => ({
          trackId: i + 1, type: "TEXT", subtype: "SUBTITLES", trackContentId: track.url, trackContentType: "text/vtt",
          name: track.name, language: track.language || "fr",
        })),
      },
    });
  }

  control(content) {
    if (this.media === null) return Promise.resolve();
    return this.ask(this.app.transportId, "media", { mediaSessionId: this.media, ...content });
  }

  play() { return this.control({ type: "PLAY" }); }

  pause() { return this.control({ type: "PAUSE" }); }

  goTo(position) { return this.control({ type: "SEEK", currentTime: position }); }

  refresh() { return this.control({ type: "GET_STATUS" }); }

  showSubtitle(index) {
    return this.control({ type: "EDIT_TRACKS_INFO", activeTrackIds: [...this.sounds.slice(0, 1), ...(index < 0 ? [] : [index + 1])] });
  }

  setVolume(level) { return this.ask(RECEIVER, "receiver", { type: "SET_VOLUME", volume: { level } }); }

  setMuted(muted) { return this.ask(RECEIVER, "receiver", { type: "SET_VOLUME", volume: { muted } }); }

  // Leave the TV as it was
  async close() {
    if (this.app && !this.isOver) {
      await this.ask(RECEIVER, "receiver", { type: "STOP", sessionId: this.app.sessionId }).catch(() => {});
    }
    this.end();
  }

  end(error, reason = "left") {
    if (this.isOver) return;
    this.isOver = true;
    clearInterval(this.heart);
    for (const { reject, timer } of this.waiting.values()) {
      clearTimeout(timer);
      reject(error || new Error("The TV is no longer connected"));
    }
    this.waiting.clear();
    if (this.socket) this.socket.destroy();
    this.emit("end", { error, reason });
  }
}

module.exports = { findDevices, CastSession };
