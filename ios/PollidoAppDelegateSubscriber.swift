import ExpoModulesCore
import UserNotifications

/// Uygulama açılışında SDK'yı başlatır ve bildirim olaylarını kendiliğinden SDK'ya iletir.
/// Anahtar, config eklentisinin Info.plist'e yazdığı `PollidoSDKKey` alanından okunur.
public class PollidoAppDelegateSubscriber: ExpoAppDelegateSubscriber {
  public func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
  ) -> Bool {
    let info = Bundle.main.infoDictionary
    guard let key = info?["PollidoSDKKey"] as? String, !key.isEmpty else {
      NSLog("[Pollido] SDK anahtarı bulunamadı. app.json içindeki pollido-expo eklentisine sdkKey ekleyip uygulamayı yeniden derleyin.")
      return true
    }
    let base = (info?["PollidoAPIBase"] as? String).flatMap(URL.init(string:)) ?? URL(string: "https://api.pollido.com")!

    #if DEBUG
    Pollido.debugLogging = true
    #endif
    Pollido.start(sdkKey: key, apiBase: base)
    FirstRender.shared.observe()
    PollidoNotificationDelegate.shared.install()

    // İzin daha önce verildiyse (Pollido'dan ya da uygulamanın kendi akışından) cihazı Apple'a kaydet
    guard !PushOptOut.isOn else { return true }
    UNUserNotificationCenter.current().getNotificationSettings { settings in
      guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
      DispatchQueue.main.async { UIApplication.shared.registerForRemoteNotifications() }
    }
    return true
  }

  public func application(
    _ application: UIApplication,
    didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
  ) {
    // Uygulamanın başka bir bildirim paketi de kayıt isteyebilir; kapatan kullanıcıyı yeniden kaydetme
    guard !PushOptOut.isOn else { return }
    Pollido.setPushToken(deviceToken)
  }

  /// Paneldeki "Test cihazı ekle" QR kodu
  public func application(
    _ app: UIApplication,
    open url: URL,
    options: [UIApplication.OpenURLOptionsKey: Any] = [:]
  ) -> Bool {
    Pollido.handleURL(url)
  }
}

/// iOS tek bir bildirim temsilcisi tutar. Pollido bildirimlerini SDK işler; diğer bütün bildirimler
/// uygulamanın önceki temsilcisine (ör. expo-notifications) olduğu gibi iletilir.
final class PollidoNotificationDelegate: NSObject, UNUserNotificationCenterDelegate {
  static let shared = PollidoNotificationDelegate()
  private weak var next: UNUserNotificationCenterDelegate?

  func install() {
    let center = UNUserNotificationCenter.current()
    guard center.delegate !== self else { return }
    next = center.delegate
    center.delegate = self
  }

  func userNotificationCenter(
    _ center: UNUserNotificationCenter,
    willPresent notification: UNNotification,
    withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
  ) {
    // Uygulama açıkken gelen Pollido bildirimi de görünsün
    if Pollido.isPollidoNotification(notification.request.content.userInfo) {
      completionHandler([.banner, .list, .sound])
      return
    }
    let answered: Void? = next?.userNotificationCenter?(center, willPresent: notification, withCompletionHandler: completionHandler)
    if answered == nil { completionHandler([]) }
  }

  func userNotificationCenter(
    _ center: UNUserNotificationCenter,
    didReceive response: UNNotificationResponse,
    withCompletionHandler completionHandler: @escaping () -> Void
  ) {
    let userInfo = response.notification.request.content.userInfo
    if Pollido.isPollidoNotification(userInfo) {
      if response.actionIdentifier == UNNotificationDefaultActionIdentifier {
        FirstRender.shared.run { Pollido.handleNotification(userInfo) }
      }
      completionHandler()
      return
    }
    let answered: Void? = next?.userNotificationCenter?(center, didReceive: response, withCompletionHandler: completionHandler)
    if answered == nil { completionHandler() }
  }

  func userNotificationCenter(_ center: UNUserNotificationCenter, openSettingsFor notification: UNNotification?) {
    next?.userNotificationCenter?(center, openSettingsFor: notification)
  }
}

/// `removePushToken` çağrıldı mı. Sonraki açılışlarda da geçerlidir;
/// `registerForPushNotifications` çağrılınca kalkar.
enum PushOptOut {
  private static let key = "pollido_expo_push_off"
  static var isOn: Bool {
    get { UserDefaults.standard.bool(forKey: key) }
    set { UserDefaults.standard.set(newValue, forKey: key) }
  }
}

/// Uygulama kapalıyken bildirime dokunulunca link, JavaScript tarafı linkleri dinlemeye
/// başlamadan açılırsa kaybolur. Bu yüzden iş, React Native ilk ekranı çizene kadar bekletilir.
/// Yalnızca ana thread'den kullanılır.
final class FirstRender {
  static let shared = FirstRender()
  private static let timeout: TimeInterval = 8
  private var done = false
  private var pending: [() -> Void] = []

  func observe() {
    NotificationCenter.default.addObserver(
      forName: NSNotification.Name("RCTContentDidAppearNotification"), object: nil, queue: .main
    ) { [weak self] _ in
      // Ekran çizildikten hemen sonra çalışan useEffect'ler dinleyicileri kurabilsin
      DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { self?.finish() }
    }
  }

  func run(_ work: @escaping () -> Void) {
    if done { return work() }
    pending.append(work)
    DispatchQueue.main.asyncAfter(deadline: .now() + Self.timeout) { [weak self] in self?.finish() }
  }

  private func finish() {
    guard !done else { return }
    done = true
    let work = pending
    pending = []
    work.forEach { $0() }
  }
}
