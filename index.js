const { requireOptionalNativeModule } = require("expo-modules-core");

// Android'de ve Expo Go'da native modül yoktur: fonksiyonlar sessizce hiçbir şey yapmaz
const native = requireOptionalNativeModule("PollidoExpo");

// undefined ve null alanlar gönderilmez
const clean = (properties) =>
  Object.fromEntries(Object.entries(properties || {}).filter(([, value]) => value != null));

const Pollido = {
  isAvailable: native != null,
  identify: (userId) => native?.identify(String(userId)),
  reset: () => native?.reset(),
  screen: (name, properties) => native?.screen(name, clean(properties)),
  track: (name, properties) => native?.track(name, clean(properties)),
  purchase: ({ orderId, ...properties } = {}) =>
    native?.purchase(orderId == null ? null : String(orderId), clean(properties)),
  closePopup: () => native?.closePopup(),
  registerForPushNotifications: async () => (native ? native.registerForPushNotifications() : false),
  removePushToken: () => native?.removePushToken(),
  getAnonymousId: () => native?.getAnonymousId() ?? null,
};

module.exports = { Pollido, default: Pollido };
Object.defineProperty(module.exports, "__esModule", { value: true });
