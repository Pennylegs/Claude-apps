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
- **SOUND** opens a panel with three parts.
- **VOICE:** eleven voices, all played the same way (the crank drives the volume, and the drones and chords still work):
  - **Gurdy:** the acoustic instrument.
  - **Electric:** an overdriven pickup sound, with a wah-like filter that opens as you spin faster, plus echo.
  - **Pipes:** a reedy chanter over loud drones. The bag keeps sounding for a moment after you stop.
  - **Organ:** drawbar tones with a rotating-speaker wobble and key click. The wheel works the bellows.
  - **Nyckel:** a keyed fiddle whose sympathetic strings ring on after each note.
  - **Synth:** detuned saw waves through a resonant filter that the wheel sweeps, plus echo.
  - **Choir:** an "aah" vowel singing over hummed drones.
  - **Sitar:** a bright, twangy string over a ringing cloud of sympathetic strings.
  - **Accordion:** two reeds tuned slightly apart, so they beat ("musette"). The wheel works the bellows.
  - **Glass:** pure sine tones, like a wet finger on a glass rim. It's a clean base for building sounds with HARMONICS.
  - **Throat:** overtone singing. A low drone with a whistle on top that climbs the harmonic series as you crank faster.

  Gurdy, Electric and Synth have the buzzing bridge. For the others, BUZZ AT shows "—".
- **HARMONICS:** eight drawbars that add overtones, locked in phase with every melody note (and chord note).
  - **½** adds an octave below.
  - **2–8** add the 2nd to 8th harmonics: octave, 12th, two octaves, 17th, 19th, flat 21st, three octaves.
  - Drag the bars, or tap a recipe: Pure, Octaves, Fifths, Bright or Bell. They layer on top of any voice.
- **SPACE:** the room around the sound: the voice's own, Dry, Room, Hall or Cathedral. The sound is now in stereo, with chorus, ping-pong echo, stereo reverb, and the drone's sympathetic strings split left and right.
- **LOOP** (the strip above the wheel):
  - Tap **Record**, play, then tap **Close loop** on the beat. The loop length is set then, and it starts playing back straight away.
  - **Add layer** records on top of the loop, so you can stack a drone line, then a melody, then a harmony. Tap again to stop adding.
  - **Stop** and **Play** pause the loop and start it again.
  - **Undo** removes the last layer.
  - **Clear** needs two taps.
  - A loop can be up to 32 seconds. The strip shows how far through the loop you are and how many layers it has.
- To hear every voice plus a loop being built in layers, play `release/EasyGurdy-voice-tour.wav` (stereo).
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
g++ -O2 -std=c++17 -I app/src/main/cpp app/src/test/cpp/synth_test.cpp -o synth_test && ./synth_test test.wav voice_tour.wav
```

Builds are signed with `debug.keystore` if it exists in the project root, so new versions install over old ones.
The keystore isn't checked in; keep a copy of it somewhere safe.

## Code map

- `app/src/main/cpp/gurdy_presets.h`: the eleven voices, one table row each. To add a voice, add a row here and its name to `SOUND_NAMES` in `GurdyView.java`; a unit test checks that the two lists match.
- `app/src/main/cpp/gurdy_synth.h`: the sound engine: strings bowed by the wheel, drones, buzzing bridge, body resonance, harmonic drawbars, stereo effects and the `Looper`. Header-only, so it can be tested on a desktop.
- `app/src/main/cpp/gurdy_engine.cpp`: low-latency output through [Oboe](https://github.com/google/oboe), plus the JNI bridge.
- `app/src/main/java/app/easygurdy/GurdyView.java`: the whole UI: layouts, touch handling and drawing.
- `app/src/main/java/app/easygurdy/Music.java`: keys, scales and chords.
