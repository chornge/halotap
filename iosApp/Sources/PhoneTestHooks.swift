import Foundation

/// What an automated check needs the iPhone app to do differently, in one place.
///
/// Behind `#if DEBUG`, so a release build never reads the arguments. It exists because `simctl`
/// cannot tap: `make pair-check` has to put a channel into the form and save it without a
/// finger, to prove a channel crosses WatchConnectivity and lands in the watch's Keychain.
enum PhoneTestHooks {

    /// `-halotapSaveChannel none` or `-halotapSaveChannel https://...`: saved and sent exactly
    /// as if it had been entered in the form and the save button pressed. Nil when absent.
    static var channelToSave: (kind: ChannelModel.Kind, url: String)? {
        #if DEBUG
        guard let value = UserDefaults.standard.string(forKey: "halotapSaveChannel") else { return nil }
        return value == "none" ? (.none, "") : (.webhook, value)
        #else
        return nil
        #endif
    }
}
