# Luma — local-first Android companion

A from-scratch Android MVP based on the supplied technical blueprint. The interface follows Material You patterns with a custom warm paper, violet, coral, and mint palette.

## Included
- Dashboard, Assist, Companion, and Settings screens built with Jetpack Compose / Material 3.
- Cute Kuku profile page with always-listening guidance and a summary of supported actions.
- Long-running, on-device voice recognition using a selectable bundled Vosk Indian English or Hindi model; the selected model is prepared on first activation. Assist's one-shot mic uses Android's speech service in the selected language.
- Spoken replies through Android text-to-speech for supported local questions, command results, and help.
- Offline answers for time, date, battery, simple arithmetic, greetings, and basic phone help. Open-ended AI knowledge answers require an AI service, which is not configured.
- Local deterministic command parser for back, scroll, tap-by-label, and text entry.
- Expanded phone commands: Home, Back, Recents, notifications, Quick Settings, screenshots (Android 9+), scroll, swipe, tap/long-press by visible label, open an installed app, type into the focused text field, open the camera, prepare calls and message drafts, and tap a selected item's visible Delete/Trash control after confirmation.
- Small typo tolerance for command words and common polite/filler phrasing; dictated text is preserved as spoken.
- Accessibility service for screen actions, launcher app names, a 500 ms cooldown, and one deterministic action per spoken request.
- User-started continuous command listening with an ongoing microphone notification and a streaming audio session (no repeated speech-recognizer restart between commands).
- Floating command field for typed cross-app commands; sensitive-sounding requests pause at an overlay confirmation.
- Confirmation pause for financial, purchase, password-reset, and deletion language.
- Draggable animated overlay companion; hides when the screen turns off. Transparent screen areas pass touches through.
- Optional Node.js AI backend in `backend/`; the OpenAI API key stays on that server. The backend handles general text questions in English and Hindi; phone commands stay on-device.

## Build
Open this folder in Android Studio, let Gradle sync, then run `app` on an Android 8.0+ device or emulator. This source checkout does not include a Gradle wrapper. An Android SDK and JDK 17 are required.

## Device setup
1. Enable Luma under Android Settings → Accessibility → Downloaded apps to allow screen actions.
2. Grant microphone permission to use voice input. In Companion, select English or हिन्दी. Cross-app continuous commands use the selected bundled offline model and do not need your phone's speech provider or an internet connection. The first activation prepares the model and may take a little while. Hindi recognition adds about 42 MB to the installer and uses extra device storage and memory.
3. Grant “Display over other apps” before enabling the companion.

## Quick start on a phone
1. Install `app/build/outputs/apk/debug/app-debug.apk` (or run the `app` configuration from Android Studio).
2. Open Luma and grant microphone access when Android asks.
3. In **Settings → Screen actions**, turn on Luma in Android Accessibility settings.
4. In **Companion**, allow “Display over other apps” and tap **Bring Luma to my screen**.
5. Tap **Always listen for commands** while Luma is open. Android keeps an ongoing microphone notification; tap its **Stop mic** action or **Turn off microphone** when finished.
6. Open the app you want to control and say a short command directly (for example, “scroll down” or “tap Search”). No wake phrase is needed. Tap the small floating avatar to expand the typed-command controls. Review any confirmation prompt.

## Connect AI answers
Follow [backend/README.md](backend/README.md) to run the backend and configure its URL and access token under **Settings → AI Knowledge**. OpenAI API usage may incur charges. Do not put the OpenAI key in the Android app.

For a first smoke check, try **open Settings** from the Assist screen, then try **scroll down** using the floating panel while Settings is open. Avoid testing destructive or financial actions in real apps.

## Current limits
- Luma cannot safely or reliably execute every action on every phone. It only uses Android accessibility actions and what the app on screen exposes; protected system screens and unlabeled controls may not respond. Calls open the dialer for the user to place the call; messages open an editable draft for the user to send; camera opens for the user to tap the shutter. Delete requires selecting the file/photo first, confirming in Luma, and any additional confirmation requested by the phone/app.
- Hindi and English text-to-speech voices depend on the voice data installed on the Android device. If Hindi speech data is missing, install it in Android Text-to-speech settings; Hindi recognition remains bundled on-device.
- The parser supports one deterministic action per request (scroll, back, tap by label, type into a non-password field, or open a launcher app). It does not plan arbitrary multi-step macros.
- Cross-app continuous listening uses one selected Vosk model (small Indian English or Hindi) on device. It needs extra storage, memory, and battery; command recognition accuracy depends on the speaker and environment. The Assist screen's one-shot mic uses the Android speech provider in the selected language.
- The avatar is a light custom drawing rather than a sprite/physics engine. Edge snapping, fullscreen suppression, keyboard/window collision, and battery reactions are not implemented.
- Sensitive-looking commands require a manual overlay confirmation; passwords are never typed. Screen contents are not persisted by Luma.
- This debug APK is for personal testing. Before public store release, update target/compile SDK and review the Accessibility API disclosure/declaration and store policies. Play approval is not guaranteed.
