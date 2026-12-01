import Foundation

/// Lets a script save a channel without tapping, which `simctl` cannot do. Behind `#if DEBUG`,
/// so a release build never reads the arguments.
enum PhoneTestHooks {

    /// The `uiTestReset` launch argument forgets the saved channel: the Keychain outlives
    /// deleting the app, so a UI test cannot start clean any other way.
    static func resetIfAsked(_ store: KeychainSettingsStore) -> KeychainSettingsStore {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("uiTestReset") { store.removeAll() }
        #endif
        return store
    }

    /// `-halotapSaveChannel none` or `-halotapSaveChannel https://...`: saved and sent as if
    /// entered in the form.
    static var channelToSave: (kind: ChannelModel.Kind, url: String)? {
        #if DEBUG
        guard let value = UserDefaults.standard.string(forKey: "halotapSaveChannel") else { return nil }
        return value == "none" ? (.none, "") : (.webhook, value)
        #else
        return nil
        #endif
    }
}
