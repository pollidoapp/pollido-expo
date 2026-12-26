require 'json'

package = JSON.parse(File.read(File.join(__dir__, '..', 'package.json')))

Pod::Spec.new do |s|
  s.name           = 'PollidoExpo'
  s.version        = package['version']
  s.summary        = package['description']
  s.description    = package['description']
  s.license        = package['license']
  s.author         = 'Pollido'
  s.homepage       = package['homepage']
  s.platforms      = { :ios => '15.1' }
  s.swift_version  = '5.9'
  s.source         = { git: 'https://github.com/pollidoapp/pollido-expo.git' }
  s.static_framework = true

  s.dependency 'ExpoModulesCore'

  # PollidoSDK: pollido-ios-sdk deposundan kopyalanır (scripts/sync-ios-sdk.sh).
  # PollidoNotificationService ana uygulamaya değil, bildirim eklentisine girer.
  s.source_files     = '*.swift', 'PollidoSDK/**/*.swift'
  s.resource_bundles = { 'PollidoExpo_privacy' => ['PollidoSDK/Resources/PrivacyInfo.xcprivacy'] }
  s.pod_target_xcconfig = { 'DEFINES_MODULE' => 'YES' }
end
