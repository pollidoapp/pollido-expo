const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { readOptions } = require("../app.plugin.js");

describe("config eklentisi ayarları", () => {
  it("public anahtarı kabul eder", () => {
    assert.deepEqual(readOptions({ sdkKey: " pk_test_x " }), { sdkKey: "pk_test_x", apiBase: undefined, pushImages: false });
  });
  it("eksik, secret ve geçersiz anahtarı reddeder", () => {
    assert.throws(() => readOptions(), /sdkKey/);
    assert.throws(() => readOptions({ sdkKey: "sk_live_x" }), /secret/);
    assert.throws(() => readOptions({ sdkKey: "abc" }), /geçersiz/);
    assert.throws(() => readOptions({ sdkKey: "pk_x", apiBase: "ftp://x" }), /apiBase/);
  });
});
