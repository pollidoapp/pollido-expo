/** Düz değerler: metin, sayı, true/false. Liste ve iç içe nesne gönderilmez. */
export type PollidoProperties = Record<string, string | number | boolean>;

export declare const Pollido: {
  /** Native SDK bu ortamda var mı (Expo Go ve Android'de false). */
  readonly isAvailable: boolean;
  /** Kullanıcı giriş yapınca kendi sisteminizdeki kullanıcı numarasını gönderin. E-posta veya telefon göndermeyin. */
  identify(userId: string | number): void;
  /** Kullanıcı çıkış yapınca çağırın. */
  reset(): void;
  /** Her ekran açıldığında ekranın adını gönderin. */
  screen(name: string, properties?: PollidoProperties): void;
  /** Hedefleme için olay gönderir. */
  track(name: string, properties?: PollidoProperties): void;
  /** Satış tamamlandığında çağırın. */
  purchase(options?: { orderId?: string | number; [key: string]: string | number | boolean | undefined }): void;
  /** Açık popup'ı kapatır. */
  closePopup(): void;
  /** Bildirim izni ister. Kullanıcı izin verdiyse true döner. */
  registerForPushNotifications(): Promise<boolean>;
  /** Bu cihaza Pollido bildirimi gönderilmesini durdurur. */
  removePushToken(): void;
  /** Cihazın anonim kimliği (destek ve test için). */
  getAnonymousId(): string | null;
};

export default Pollido;
