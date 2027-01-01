// Turns one MPEG-TS segment into fragmented MP4, for a TV's player that cannot
// combine france.tv's separate audio and video TS streams. mux.js does the
// work (the same transmuxer hls.js uses). Each segment is transmuxed on its
// own; keepOriginalTimestamps makes each one keep the timing of its TS, so the
// audio and the video stay in step without tracking state between segments.
"use strict";

const muxjs = require("./vendor/mux.min.js");

/** Resolves to { init, data }: the fMP4 init segment (ftyp+moov) and the media (moof+mdat). */
function transmux(tsBytes) {
  return new Promise((resolve, reject) => {
    const transmuxer = new muxjs.mp4.Transmuxer({ keepOriginalTimestamps: true });
    let init = null;
    const parts = [];
    transmuxer.on("data", (segment) => {
      if (!init && segment.initSegment && segment.initSegment.length) init = Buffer.from(segment.initSegment);
      if (segment.data && segment.data.length) parts.push(Buffer.from(segment.data));
    });
    transmuxer.on("done", () => {
      if (!init || !parts.length) reject(new Error("the TS piece gave no fMP4"));
      else resolve({ init, data: Buffer.concat(parts) });
    });
    try {
      transmuxer.push(tsBytes instanceof Uint8Array ? tsBytes : new Uint8Array(tsBytes));
      transmuxer.flush();
    } catch (err) {
      reject(err);
    }
  });
}

module.exports = { transmux };
