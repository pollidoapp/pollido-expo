// Expo config eklentisi: anahtarı ve iOS push ayarlarını uygulamaya yazar.
//   ["pollido-expo", { "sdkKey": "pk_live_...", "pushImages": true }]
const fs = require("fs");
const path = require("path");
const {
  withInfoPlist,
  withEntitlementsPlist,
  withDangerousMod,
  withXcodeProject,
  createRunOncePlugin,
} = require("expo/config-plugins");
const pkg = require("./package.json");

const EXTENSION = "PollidoNotificationService";

function readOptions(options) {
  const { sdkKey, apiBase, pushImages = false } = options || {};
  if (typeof sdkKey !== "string" || !sdkKey.trim()) {
    throw new Error('pollido-expo: "sdkKey" gerekli. Pollido panelindeki public anahtarı (pk_...) yazın.');
  }
  const key = sdkKey.trim();
  if (key.startsWith("sk_")) {
    throw new Error("pollido-expo: secret anahtar (sk_) uygulamaya konulmamalı. Public anahtarı (pk_...) kullanın.");
  }
  if (!key.startsWith("pk_")) {
    throw new Error("pollido-expo: sdkKey geçersiz. Public anahtar pk_ ile başlar.");
  }
  if (apiBase !== undefined && !/^https?:\/\//.test(apiBase)) {
    throw new Error("pollido-expo: apiBase https:// ile başlayan bir adres olmalı.");
  }
  return { sdkKey: key, apiBase, pushImages };
}

const withKeys = (config, { sdkKey, apiBase }) =>
  withInfoPlist(config, (c) => {
    c.modResults.PollidoSDKKey = sdkKey;
    if (apiBase) c.modResults.PollidoAPIBase = apiBase;
    else delete c.modResults.PollidoAPIBase;
    return c;
  });

// Başka bir eklenti (ör. expo-notifications) yazdıysa ona dokunulmaz
const withPushEntitlement = (config) =>
  withEntitlementsPlist(config, (c) => {
    c.modResults["aps-environment"] ??= "development";
    return c;
  });

const extensionBundleId = (config) => {
  const id = config.ios?.bundleIdentifier;
  if (!id) throw new Error("pollido-expo: pushImages için app.json içinde ios.bundleIdentifier gerekli.");
  return `${id}.${EXTENSION}`;
};

const extensionPlist = `<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleDevelopmentRegion</key><string>$(DEVELOPMENT_LANGUAGE)</string>
  <key>CFBundleDisplayName</key><string>${EXTENSION}</string>
  <key>CFBundleExecutable</key><string>$(EXECUTABLE_NAME)</string>
  <key>CFBundleIdentifier</key><string>$(PRODUCT_BUNDLE_IDENTIFIER)</string>
  <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
  <key>CFBundleName</key><string>$(PRODUCT_NAME)</string>
  <key>CFBundlePackageType</key><string>$(PRODUCT_BUNDLE_PACKAGE_TYPE)</string>
  <key>CFBundleShortVersionString</key><string>$(MARKETING_VERSION)</string>
  <key>CFBundleVersion</key><string>$(CURRENT_PROJECT_VERSION)</string>
  <key>NSExtension</key>
  <dict>
    <key>NSExtensionPointIdentifier</key><string>com.apple.usernotifications.service</string>
    <key>NSExtensionPrincipalClass</key><string>$(PRODUCT_MODULE_NAME).NotificationService</string>
  </dict>
</dict>
</plist>
`;

const withExtensionFiles = (config) =>
  withDangerousMod(config, [
    "ios",
    (c) => {
      const dir = path.join(c.modRequest.platformProjectRoot, EXTENSION);
      fs.mkdirSync(dir, { recursive: true });
      const source = path.join(__dirname, "ios", "PollidoNotificationService", "PollidoNotificationService.swift");
      fs.copyFileSync(source, path.join(dir, "PollidoNotificationService.swift"));
      fs.writeFileSync(
        path.join(dir, "NotificationService.swift"),
        "class NotificationService: PollidoNotificationService {}\n",
      );
      fs.writeFileSync(path.join(dir, `${EXTENSION}-Info.plist`), extensionPlist);
      return c;
    },
  ]);

const withExtensionTarget = (config) =>
  withXcodeProject(config, (c) => {
    const project = c.modResults;
    const configurations = () =>
      Object.values(project.pbxXCBuildConfigurationSection()).filter((x) => x.buildSettings);

    if (!project.pbxTargetByName(EXTENSION)) {
      const sources = ["NotificationService.swift", "PollidoNotificationService.swift"];
      const group = project.addPbxGroup([...sources, `${EXTENSION}-Info.plist`], EXTENSION, EXTENSION);
      project.addToPbxGroup(group.uuid, project.getFirstProject().firstProject.mainGroup);

      // xcode paketi bu bölümler yoksa hedef bağımlılığını sessizce atlar
      const objects = project.hash.project.objects;
      objects.PBXTargetDependency ||= {};
      objects.PBXContainerItemProxy ||= {};

      const target = project.addTarget(EXTENSION, "app_extension", EXTENSION, extensionBundleId(c));
      project.addBuildPhase(sources, "PBXSourcesBuildPhase", "Sources", target.uuid);
      project.addBuildPhase([], "PBXFrameworksBuildPhase", "Frameworks", target.uuid);
      project.addBuildPhase([], "PBXResourcesBuildPhase", "Resources", target.uuid);
    }

    // Sürüm ve iOS alt sınırı ana uygulamayla aynı olmalı (App Store kuralı)
    const app = configurations().find(
      (x) => x.buildSettings.INFOPLIST_FILE && x.buildSettings.PRODUCT_NAME !== `"${EXTENSION}"`,
    );
    const minimum = configurations().find((x) => x.buildSettings.IPHONEOS_DEPLOYMENT_TARGET);
    for (const { buildSettings } of configurations()) {
      if (buildSettings.PRODUCT_NAME !== `"${EXTENSION}"`) continue;
      Object.assign(buildSettings, {
        INFOPLIST_FILE: `"${EXTENSION}/${EXTENSION}-Info.plist"`,
        PRODUCT_BUNDLE_IDENTIFIER: `"${extensionBundleId(c)}"`,
        IPHONEOS_DEPLOYMENT_TARGET: minimum?.buildSettings.IPHONEOS_DEPLOYMENT_TARGET ?? "15.1",
        MARKETING_VERSION: c.version ?? "1.0",
        CURRENT_PROJECT_VERSION: `"${c.ios?.buildNumber ?? "1"}"`,
        SWIFT_VERSION: "5.0",
        TARGETED_DEVICE_FAMILY: '"1,2"',
        CODE_SIGN_STYLE: "Automatic",
        APPLICATION_EXTENSION_API_ONLY: "YES",
        SKIP_INSTALL: "YES",
      });
      const team = app?.buildSettings.DEVELOPMENT_TEAM;
      if (team) buildSettings.DEVELOPMENT_TEAM = team;
    }
    return c;
  });

// EAS Build eklentinin imzasını da kendisi hazırlasın
function withEasExtension(config) {
  const extra = (config.extra ??= {});
  const ios = (((extra.eas ??= {}).build ??= {}).experimental ??= {}).ios ??= {};
  const list = (ios.appExtensions ??= []);
  if (!list.some((x) => x.targetName === EXTENSION)) {
    list.push({ targetName: EXTENSION, bundleIdentifier: extensionBundleId(config) });
  }
  return config;
}

const withPollido = (config, options) => {
  const settings = readOptions(options);
  config = withPushEntitlement(withKeys(config, settings));
  if (settings.pushImages) {
    config = withEasExtension(withExtensionTarget(withExtensionFiles(config)));
  }
  return config;
};

module.exports = createRunOncePlugin(withPollido, pkg.name, pkg.version);
module.exports.readOptions = readOptions;
