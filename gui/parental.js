// The parental code: 4 digits asked to leave the Children side, and a question to
// remove it if it is forgotten. The lock can be off, and the code kept. Neither the code nor the answer is kept as typed.
// The Android TV app has the same rules, in Parental.kt.
"use strict";

const { createHash, randomBytes } = require("node:crypto");

const LENGTH = 4;
const MAX_TRIES = 5;
const WAIT = 60_000; // ms, after as many wrong ones

const hash = (text, salt) => createHash("sha256").update(`${salt}:${text}`).digest("hex");
// Capitals, accents and spaces do not matter in an answer
const simplify = (text) => text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/\s+/g, " ").trim();
const isCode = (code) => /^\d{4}$/.test(code);

function create(code, question, answer, lock = true) {
  const salt = randomBytes(16).toString("hex");
  return { lock, salt, code: hash(code, salt), question: question.trim(), answer: hash(simplify(answer), salt), wrong: 0, until: 0 };
}

// What was saved, or null if it is not a whole one
function read(saved) {
  if (!saved || !["salt", "code", "question", "answer"].every((key) => typeof saved[key] === "string" && saved[key])) return null;
  return { ...saved, lock: saved.lock !== false, wrong: Number(saved.wrong) || 0, until: Number(saved.until) || 0 };
}

// How long until the next try, in ms. Never more than WAIT, even if the clock went back.
const waitLeft = ({ until }, now = Date.now()) => Math.min(Math.max(until - now, 0), WAIT);

// Tries a code, or an answer. `saved` counts the wrong ones; none is right during the wait.
function attempt(saved, isRight, now) {
  if (waitLeft(saved, now)) return false;
  saved.wrong = isRight ? 0 : saved.wrong + 1;
  if (saved.wrong >= MAX_TRIES) Object.assign(saved, { wrong: 0, until: now + WAIT });
  return isRight;
}
const tryCode = (saved, code, now = Date.now()) => attempt(saved, hash(code, saved.salt) === saved.code, now);
const tryAnswer = (saved, answer, now = Date.now()) => attempt(saved, hash(simplify(answer), saved.salt) === saved.answer, now);

module.exports = { LENGTH, isCode, simplify, create, read, waitLeft, tryCode, tryAnswer };
