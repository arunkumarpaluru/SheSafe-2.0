"use strict";

const SHARE_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

function isValidShareToken(value) {
  return typeof value === "string" && SHARE_TOKEN_PATTERN.test(value);
}

function isValidLocationPoint({ latitude, longitude, capturedAtMillis }, now = Date.now()) {
  return Number.isFinite(latitude) &&
    latitude >= -90 && latitude <= 90 &&
    Number.isFinite(longitude) &&
    longitude >= -180 && longitude <= 180 &&
    Number.isFinite(capturedAtMillis) &&
    Math.abs(now - capturedAtMillis) <= 5 * 60 * 1000;
}

module.exports = { isValidShareToken, isValidLocationPoint };
