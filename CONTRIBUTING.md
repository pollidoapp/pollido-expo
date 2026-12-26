# Geliştirme notları

Bu dosya npm paketine girmez.

- `ios/PollidoSDK` ve `ios/PollidoNotificationService` klasörleri [pollido-ios-sdk](https://github.com/pollidoapp/pollido-ios-sdk) deposundan kopyalanır, elle değiştirmeyin. Yeni sürüm için `./scripts/sync-ios-sdk.sh <etiket>` çalıştırın.
- `android/src/main/java/com/pollido/sdk`, `android/src/main/res` ve `android/consumer-rules.pro` [pollido-android-sdk](https://github.com/pollidoapp/pollido-android-sdk) deposundan kopyalanır, elle değiştirmeyin. Yeni sürüm için `./scripts/sync-android-sdk.sh <etiket>` çalıştırın.
- `README.md`, geliştirici rehberinin İngilizce Expo sayfasından üretilir, elle değiştirmeyin. Önce rehberi güncelleyin, sonra `node scripts/sync-readme.mjs` çalıştırın.
- npm'deki README yalnızca yeni bir sürüm yayınlanınca değişir.
