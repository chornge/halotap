import Foundation

/// Lets a script save a channel without tapping, which `simctl` cannot do. Behind `#if DEBUG`,
/// so a release build never reads the arguments.
enum PhoneTestHooks {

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
