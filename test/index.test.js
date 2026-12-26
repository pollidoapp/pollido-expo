// JS katmanı: native modül varken doğru iletir, yokken (Android, Expo Go) sessiz kalır
const { describe, it } = require("node:test");
const assert = require("node:assert/strict");
const Module = require("node:module");

const load = (native) => {
  const original = Module._load;
  Module._load = (request, ...rest) =>
    request === "expo-modules-core" ? { requireOptionalNativeModule: () => native } : original(request, ...rest);
  try {
    delete require.cache[require.resolve("../index.js")];
    return require("../index.js").Pollido;
  } finally {
    Module._load = original;
  }
};

describe("Pollido", () => {
  it("native modül yoksa hata vermez", async () => {
    const p = load(null);
    assert.equal(p.isAvailable, false);
    p.identify("1"); p.reset(); p.screen("Sepet"); p.track("X"); p.purchase(); p.closePopup(); p.removePushToken();
    assert.equal(await p.registerForPushNotifications(), false);
    assert.equal(p.getAnonymousId(), null);
  });

  it("değerleri düzenleyip native modüle iletir", () => {
    const calls = [];
    const p = load(new Proxy({}, { get: (_, name) => (...args) => calls.push([name, ...args]) }));
    p.identify(42);
    p.screen("Sepet");
    p.track("Add To Cart", { sku: "X1", price: 9.5, bos: undefined, yok: null });
    p.purchase({ orderId: 7, total: 99 });
    p.purchase();
    assert.deepEqual(calls, [
      ["identify", "42"],
      ["screen", "Sepet", {}],
      ["track", "Add To Cart", { sku: "X1", price: 9.5 }],
      ["purchase", "7", { total: 99 }],
      ["purchase", null, {}],
    ]);
  });
});
