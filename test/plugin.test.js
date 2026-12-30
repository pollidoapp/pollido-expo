const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const { readOptions, ownScheme } = require("../app.plugin.js");

describe("config eklentisi ayarları", () => {
  it("public anahtarı kabul eder", () => {
    assert.deepEqual(readOptions({ sdkKey: " pk_test_x " }), { sdkKey: "pk_test_x", apiBase: undefined, pushImages: false, androidIcon: undefined });
  });
  it("test cihazı QR kodu için uygulamanın kendi adres şemasını seçer", () => {
    assert.equal(ownScheme({ scheme: "MyApp" }), "myapp");
    assert.equal(ownScheme({ scheme: ["fb123", "com.googleusercontent.apps.1", "myapp"] }), "myapp");
    assert.equal(ownScheme({ scheme: "ortak", android: { scheme: "droid" } }), "droid");
    assert.equal(ownScheme({}), undefined);
  });
  it("eksik, secret ve geçersiz anahtarı reddeder", () => {
    assert.throws(() => readOptions(), /sdkKey/);
    assert.throws(() => readOptions({ sdkKey: "sk_live_x" }), /secret/);
    assert.throws(() => readOptions({ sdkKey: "abc" }), /geçersiz/);
    assert.throws(() => readOptions({ sdkKey: "pk_x", apiBase: "ftp://x" }), /apiBase/);
    assert.throws(() => readOptions({ sdkKey: "pk_x", androidIcon: "ikon.svg" }), /androidIcon/);
  });
});
