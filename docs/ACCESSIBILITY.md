# Accessibility

F.R.I.D.A.Y is built with Jetpack Compose and Material 3 and relies on Android system accessibility services (TalkBack, font scaling, switch access) rather than in-app accessibility settings.

## What is in place

- **TalkBack labels:** icon-only controls carry content descriptions, for example "Open navigation drawer", "New chat", "Voice input", "Delete session", and "Clear search" in the drawer search.
- **Font scaling:** text uses scalable units, so the system display/font size setting scales interface text.
- **Dark theme:** the app ships a dark color scheme. Readability depends on contrast in that scheme; there is no separate light-theme accessibility variant to check.
- **Status as text:** generation state, model status, and errors are shown as text in addition to any color or icon cues.

## Verification checklist (for contributors)

Run through this list on an emulator or device when a change touches navigation, chat, dialogs, or settings:

1. **TalkBack walkthrough:** enable TalkBack and traverse, in order: chat header, message list (including copy/speak actions on a reply), composer and voice input, model/provider picker chip, thinking chip, bottom-sheet model picker, navigation drawer (sessions, search field, templates, settings), templates dialog (list, Use, Close, New template), and Settings rows.
2. **Font scaling:** set system font size to the largest setting and check chat, drawer, templates dialog, and Settings for clipped or overlapping text, especially long model paths and the diagnostics block.
3. **Portrait, landscape, and IME:** rotate the device and open/close the keyboard in chat, conversation search, and template/search fields. The composer and dialog buttons must stay reachable (`adjustResize` is set on the main activity). Check that hiding the keyboard returns the layout to its non-IME position.
4. **Contrast:** check secondary text (hints, timestamps, match snippets, disabled controls) over card and background surfaces in the dark scheme. Flag any text that is hard to read at arm's length.
5. **Touch targets:** confirm primary actions (send/voice, drawer rows, dialog buttons) are comfortably tappable without precise aim.

## Known limitations

- No formal WCAG audit has been performed on this app. The checklist above is the current level of verification; treat "audited" claims with caution.
- Accessibility depends on system services: there are no in-app toggles for TalkBack verbosity, font size, or contrast beyond the Android system settings.
- Long technical strings (model file paths, the diagnostics snapshot) are small monospace text and can wrap awkwardly at large font scales; they are also available as selectable/copyable text where the UI exposes it.
- Streaming responses update the message list continuously. TalkBack announcement behavior during streaming has not been exhaustively verified; check that a streaming reply does not produce unreadable repeated announcements, and report problems with the device and TalkBack version.
- Markdown images and links in assistant replies rely on the markdown renderer's semantics. Links that use custom schemes are dispatched to other apps, which can be surprising with TalkBack focus order.
- Emulator results (AOSP TalkBack and fonts) do not cover OEM accessibility services (for example Samsung One UI). Verify important fixes on a physical device when possible.

## Reporting accessibility problems

Open a GitHub issue with device, Android version, TalkBack version (if used), font size setting, and the screen and steps. Do not include private chat content in screenshots.
