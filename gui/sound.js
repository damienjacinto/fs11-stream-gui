// Chooses the sound track to start a video with, as Audio.kt does on the TV.
"use strict";

// The names are like "VF", "VFF : French", "French (Canadien)", "VO" or "[Original]"
const ORIGINAL_NAME = /\b(VO|original)\b/i;
const FRENCH_NAME = /\b(VF[FQI]?|french|fran[cç]ais)\b/i;
const FRENCH_CODES = ["fr", "fre", "fra"];
const NO_LANGUAGE = ["", "und", "mul", "mis", "zxx"];

// The index of the track to play, out of { name, language, isDefault }: the one
// asked for, "french" or "original", or else the one that the site plays by default
function chooseSound(tracks, audio) {
  const language = (track) => track.language.toLowerCase().split("-")[0];
  const isFrench = (track) => (NO_LANGUAGE.includes(language(track))
    ? FRENCH_NAME.test(track.name) : FRENCH_CODES.includes(language(track)));
  let found;
  if (audio === "french") {
    found = tracks.filter(isFrench);
  } else {
    found = tracks.filter((track) => ORIGINAL_NAME.test(track.name));
    // A track without a name or language could be anything
    if (!found.length) found = tracks.filter((track) => !NO_LANGUAGE.includes(language(track)) && !isFrench(track));
  }
  if (!found.length) found = tracks;
  return tracks.indexOf(found.find((track) => track.isDefault) || found[0]);
}

module.exports = { chooseSound };
