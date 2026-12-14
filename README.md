# Easy Gurdy

A simplified hurdy-gurdy for Android phones. Hold the phone sideways in both hands:
one thumb turns the wheel, the other plays the keys.

## Playing

- **Wheel (right thumb by default):** circle on it in either direction. With no spin there's no sound; spin faster for louder, brighter sound.
  - **CRANK: Hand.** The wheel stops when your finger rests still, and coasts briefly when you let go.
  - **CRANK: Flywheel.** Flick the wheel and it keeps spinning for several seconds. Rest your finger on it to brake.
  - **CRANK: Auto.** The wheel spins on its own; tap it to buzz.
- **Keys (left thumb):** the highest pressed key sets the note. With no key pressed, the open string plays the root.
- **Sliding chords:** set CHORDS to Duet, Triad or Fifths and slide along the keys. The harmony follows in parallel and stays in key.
- **Buzz (the trompette's "dog"):** spin past the red tick on the speed ring, or give the wheel a quick push each beat.
- **MORE:** drones on or off, smooth slides between notes, and a crank-on-the-left (left-handed) layout.

### Keyboard layouts

| Layout | Idea |
|---|---|
| **Thumb** (default) | 15 scale notes in three curved rows fanned around the bottom corner, sized in millimetres to fit a thumb's reach. Notes snake outward: sweep along a row for a scale run, and the next row continues right where the last one ended, so neighbouring notes are always side by side. |
| **Grid** | 3 × 5 big pads, low notes at the bottom, for fingertip playing. |
| **Rows** | One long row of scale keys, like the original key box. |
| **Piano** | All 12 notes: scale notes below, the other notes as raised keys above. |

## Building

You need Android Studio, or the Android SDK with NDK 28.2 and CMake 3.31.6.

```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # UI tests under Robolectric; screenshots go to screenshots/
g++ -O2 -std=c++17 -I app/src/main/cpp app/src/test/cpp/synth_test.cpp -o synth_test && ./synth_test out.wav
```

Builds are signed with `debug.keystore` if it exists in the project root, so new versions install over old ones.
The keystore isn't checked in; keep a copy of it somewhere safe.

## Code map

- `app/src/main/cpp/gurdy_synth.h`: the sound engine: strings bowed by the wheel, drones, buzzing bridge, body resonance. Header-only, so it can be tested on a desktop.
- `app/src/main/cpp/gurdy_engine.cpp`: low-latency output through [Oboe](https://github.com/google/oboe), plus the JNI bridge.
- `app/src/main/java/app/easygurdy/GurdyView.java`: the whole UI: layouts, touch handling and drawing.
- `app/src/main/java/app/easygurdy/Music.java`: keys, scales and chords.
