# Pollido Expo SDK

This page explains how to add Pollido to a React Native app that you build with Expo.

The `pollido-expo` package adds the iOS SDK to your app and starts it automatically when the app launches. You do not need to change settings in Xcode or write Swift code. Popups and push notifications both work with the same package.

| Platform | Requirement | Status |
| --- | --- | --- |
| iOS | Expo SDK 54 or later | Available |
| Android | — | Coming soon |

> If your app is also available on Android, you do not need to split your code by platform. Pollido functions do not cause errors on Android, they simply do nothing.

## Setup steps

**1. Install the package**

Run the command below in your project folder.

```bash
npx expo install pollido-expo
```

**2. Add your public key to app.json**

Add the public key from the API Keys page in the panel to the `plugins` list. If the install command already added a `"pollido-expo"` line to this list, replace it with the one below. The `scheme` field is needed for adding a test device. If your app already has a URL scheme, keep it as it is.

```json
{
  "expo": {
    "scheme": "myapp",
    "plugins": [
      ["pollido-expo", { "sdkKey": "pk_test_xxxxxxxx" }]
    ]
  }
}
```

**3. Rebuild your app**

The package contains native code, so you need to rebuild your app with EAS Build or on your own computer. If your project has an `ios` folder, run `npx expo prebuild --platform ios` before you build.

```bash
# EAS Build
eas build --platform ios

# Mac
npx expo run:ios --device
```

> **Warning:** Pollido does not work in Expo Go. When you first add the package or change the key, `eas update` is not enough. You need to build a new version.

## Reporting screens

Popups are shown based on the screen names you report. Call `screen` with the screen name every time the user opens a screen. If you use Expo Router or React Navigation, make this call inside `useFocusEffect`. This way, the screen is also reported when the user comes back to it.

app/cart.tsx:

```tsx
import { useCallback } from "react";
import { useFocusEffect } from "expo-router"; // React Navigation: "@react-navigation/native"
import { Pollido } from "pollido-expo";

export default function CartScreen() {
  useFocusEffect(
    useCallback(() => {
      Pollido.screen("Cart");
    }, []),
  );

  return <Cart />;
}
```

To learn how to choose screen names, see "Screen names" on [Screen targeting](https://developers.pollido.com/mobile/screen-targeting).

## Sending user, event and purchase data

The functions do the same job as in the iOS SDK. Only the syntax is different, because you call them from JavaScript.

```ts
import { Pollido } from "pollido-expo";

// After the user signs in
Pollido.identify("USER-123");

// After the user signs out
Pollido.reset();

// When the user adds a product to the cart
Pollido.track("Add To Cart", { productId: "12345", brand: "Apple", price: 8999, quantity: 1 });

// When an order is completed
Pollido.purchase({ orderId: "ORDER-2026-000123", itemCount: 2 });
```

For what to send, see [Identifying users](https://developers.pollido.com/mobile/identify), [Tracking events](https://developers.pollido.com/mobile/events) and [Purchase tracking](https://developers.pollido.com/mobile/purchase).

## Turning on push notifications

First, create your Apple key and add it to the panel. For these two steps, follow "Creating an Apple key" and "Adding the key to the panel" on [Installation](https://developers.pollido.com/push/installation). The Bundle ID is the `ios.bundleIdentifier` value in your `app.json`. Do not add the `.p8` file to your app.

Then ask the user for permission. `registerForPushNotifications` returns `true` if the user allows notifications.

```ts
const granted = await Pollido.registerForPushNotifications();
```

If your app already asks for permission, you do not need to call this function. For example, you may be asking with `expo-notifications`. In that case, once permission is given, Pollido registers the device the next time the app opens at the latest.

You do not need extra code to register the device, handle taps or open links. If a notification's link belongs to your app, it reaches your app through Expo Router or `Linking`. Pollido only handles its own notifications. Notifications from other packages, such as `expo-notifications`, keep working as before.

If your app has a setting to turn off notifications, call `removePushToken` when the user turns it off. To turn notifications back on, call `registerForPushNotifications` again.

## Showing images in notifications (optional)

iPhone does not download a notification's image by itself. To show images, turn on the `pushImages` option and rebuild your app. The package adds the required Notification Service Extension to your app for you.

app.json:

```json
["pollido-expo", { "sdkKey": "pk_test_xxxxxxxx", "pushImages": true }]
```

The extension has its own identifier and profile at Apple. To create them, EAS Build may ask you to sign in to your Apple account during the first build. Start the first build in a terminal where you can answer its questions.

> **Warning:** If your app already has a Notification Service Extension, do not turn on `pushImages`. iOS runs only one extension for a notification.

## Adding a test device

Open the new version of your app on your phone once and allow notifications. Then, in the panel, go to `Settings > Projects` and open the `Push` window of your mobile application. Click `Add test device`, give the device a name and scan the QR code with your phone's camera. Once your phone is in the list, you can send a test notification with the `Send test` button.

If you use Expo Router, you may see a "not found" screen after you scan the QR code. Your phone is still added. To avoid this screen, add the file below to your project.

app/+native-intent.tsx:

```ts
export function redirectSystemPath({ path }: { path: string }) {
  return path.includes("pollido/test-device") ? "/" : path;
}
```

## Going live

If everything works, replace the key in `app.json` with one that starts with `pk_live_` and use it to build the version you submit to the store.
