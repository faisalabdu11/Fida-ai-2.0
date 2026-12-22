# Fida Car

Native Kotlin + Jetpack Compose Android rewrite of **Fida-ai-car** (`v3.3`), designed as a landscape car head-unit and dash-mount dashboard (with portrait phone fallback).

## Features
- **Princess Avatar Companion**: All 16 original WebP avatar poses cross-faded by voice/driving state (idle, listening, thinking, speaking, warning, parked tea break), plus the full-screen `push.webp` speed warning animation.
- **Speedometer & Speed Limit Sign**: Custom Canvas neon speedometer with animated arc and gold needle, numeric km/h readout, tappable speed-limit sign (cycles manual limits `40`–`120` km/h), and docked media key controls (Prev / Play-Pause / Next).
- **Live GPS Telemetry & Foreground Service**: `TripService` tracks trip distance, moving-time average speed, fuel range, and odometer even with the screen off or app backgrounded, with calibration (%) and boot recovery (`BootReceiver`).
- **Road Speed-Limit Lookup & Warnings**: OpenStreetMap Overpass API lookup with ~110 m grid caching, mirror failover, and 2-sample confirmation. Over-limit / cap alerts trigger the full-screen warning overlay with hysteresis (2.5 s clear delay), 25 s tap-to-snooze, and repeating voice alerts every 14 s.
- **Voice I/O & Offline Command Router**: Urdu (default), English, and Arabic support with native `SpeechRecognizer` live partials, real-time RMS waveform canvas, multi-engine Android TTS with online fallback, optional hands-free mode, optional `"Fida"` wake word, and instant offline commands (speed, trip, ODO, range, limit, time, date, trip reset, music, maps/navigation, mute, language switch).
- **BYO-Key Streaming AI**: Users add their own API keys in Settings (auto-detected for Anthropic, Gemini, Groq, OpenRouter, NVIDIA, xAI, Cerebras, Fireworks, HuggingFace, Perplexity, Ollama Cloud, OpenAI, or custom OpenAI-compatible URL). Keys stay locally on-device with latency ranking and automatic failover.
- **Themes & RGB Display**: Neon, animated RGB spectrum cycling, Princess, Sport, Green, and Custom RGB sliders.
- **GPS & Permission Diagnostics**: One-tap checklist for precise location, GPS switch, foreground trip service, background location, battery optimization, and microphone, with live diagnostics readout.

## Build
- Open in Android Studio or build with Gradle (`./gradlew :app:assembleDebug`).
- Targets Android SDK 36 (minSdk 24), JDK 17/21, Kotlin + Jetpack Compose, Material 3.
