package com.pollido.expo

import com.pollido.sdk.Pollido
import expo.modules.kotlin.Promise
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** JavaScript'ten çağrılan fonksiyonlar. SDK'yı `PollidoExpoPackage` başlatır. */
class PollidoExpoModule : Module() {
  override fun definition() = ModuleDefinition {
    Name("PollidoExpo")

    Function("identify") { userId: String -> Pollido.identify(userId) }

    Function("reset") { Pollido.reset() }

    Function("screen") { name: String, properties: Map<String, Any?> -> Pollido.screen(name, properties) }

    Function("track") { name: String, properties: Map<String, Any?> -> Pollido.track(name, properties) }

    Function("purchase") { orderId: String?, properties: Map<String, Any?> -> Pollido.purchase(orderId, properties) }

    Function("closePopup") { Pollido.closePopup() }

    AsyncFunction("registerForPushNotifications") { promise: Promise ->
      Pollido.registerForPushNotifications { granted -> promise.resolve(granted) }
    }

    Function("removePushToken") { Pollido.removePushToken() }

    Function("getAnonymousId") { Pollido.anonymousId }
  }
}
