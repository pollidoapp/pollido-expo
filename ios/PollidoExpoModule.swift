import ExpoModulesCore

/// JavaScript'ten çağrılan fonksiyonlar. SDK'yı `PollidoAppDelegateSubscriber` başlatır.
public class PollidoExpoModule: Module {
  public func definition() -> ModuleDefinition {
    Name("PollidoExpo")

    Function("identify") { (userId: String) in
      Pollido.identify(userId)
    }

    Function("reset") {
      Pollido.reset()
    }

    Function("screen") { (name: String, properties: [String: Any]) in
      Pollido.screen(name, properties: properties)
    }

    Function("track") { (name: String, properties: [String: Any]) in
      Pollido.track(name, properties: properties)
    }

    Function("purchase") { (orderId: String?, properties: [String: Any]) in
      Pollido.purchase(orderId: orderId, properties: properties)
    }

    Function("closePopup") {
      Pollido.closePopup()
    }

    AsyncFunction("registerForPushNotifications") { (promise: Promise) in
      PushOptOut.isOn = false
      Pollido.registerForPushNotifications { granted in
        promise.resolve(granted)
      }
    }

    Function("removePushToken") {
      PushOptOut.isOn = true
      Pollido.removePushToken()
    }

    Function("getAnonymousId") { () -> String? in
      Pollido.anonymousId
    }
  }
}
