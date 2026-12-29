# Matrix

This is my personal fork of [SchildiChat Revenge](https://github.com/SchildiChat/schildi-revenge), a Matrix client for Android and desktop. I call it **Matrix** on my devices. It’s an independent build, unaffiliated with The Matrix.org Foundation.

SpiritCroc and the [SchildiChat contributors](https://github.com/SchildiChat/schildi-revenge/graphs/contributors) built the client I use every day. The shared Compose UI, multi-account support, space navigation, keyboard actions and SDK integration all come from their work. Thanks also to the contributors to [Element X Android](https://github.com/element-hq/element-x-android) and the [Matrix Rust SDK](https://github.com/matrix-org/matrix-rust-sdk).

Most of my changes here are vibe-coded. I use AI coding agents to implement ideas, investigate bugs and run tests on my own devices. These changes reflect my setup and can break. Please report problems with this build in this fork, and reproduce issues on upstream before taking them to SchildiChat.

## What I’ve changed

- **Emoji and reactions.** Browse or search standard emoji and room and space packs. The picker and composer search offline using aliases from [gemoji](https://github.com/github/gemoji) and [emoji-data](https://github.com/iamcal/emoji-data). Pick a reaction in one tap. The quick menu remembers custom reactions. When a bridge publishes no pack, the picker can reuse images from the latest 100 loaded timeline items. History for those images stays within the account and direct parent space, or the room if the parent is ambiguous. An emoji picked in an empty composer sends immediately. If you’re writing or editing, it goes into the draft.
- **Navigation.** Use Ctrl+B to focus the chat list, page through the timeline and jump to pinned messages or threads. Thread footers show unread and total replies.
- **Media.** Record and trim voice messages with a waveform, loop bridged GIF videos inline and open HEIC photos on Linux.
- **Room opening.** The client prepares the most recently visited conversations in the background. An encrypted snapshot can show formatted messages, sender avatars and reactions while the live timeline loads, even after a restart. The client reuses parsed messages and can keep eight recently closed live rooms for up to a minute. It has opt-in [room timing diagnostics](ANDROID.md#measuring-room-opens).
- **Local setup.** The app uses the monochrome Matrix mark, optional on-device read-aloud support and a self-hosted push migration for a specific legacy debug installation. Some integrations depend on infrastructure or native libraries specific to my devices.

Each login has a 100 MiB snapshot budget. The SDK uses a shared 2 GB media cache per login for downloads, thumbnails, avatars and custom emoji. Only eligible text messages go into snapshots. Edits and deletions of older messages can briefly lag until the live timeline arrives. Media, replies in context, read receipts and message actions rely on the live timeline. Signing out or clearing the account cache removes its snapshots.

I bring over selected upstream fixes. This branch also pins its own [SDK fork](https://github.com/tobyclh/matrix-rust-sdk). The original package IDs and data directories keep existing installations and settings usable.

## Build

Clone with submodules and use a JDK, Rust and Cargo. The first build compiles the native libraries and generates Kotlin bindings.

```sh
git clone --recurse-submodules https://github.com/tobyclh/matrix-client.git
cd matrix-client
./gradlew :composeApp:desktopTest
./gradlew :composeApp:run
```

For the Android SDK, NDK, release signing and profiling steps, see [ANDROID.md](ANDROID.md).

## License and artwork

The client is distributed under the [GNU AGPL v3](LICENSE). See [third-party licenses](third-party-licenses/) for additional notices.

The Matrix name and [icon](https://matrix.org/branding/) are trademarks of [The Matrix.org Foundation](https://matrix.org/). Their use here does not imply endorsement.
