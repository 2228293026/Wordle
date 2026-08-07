# Wordle Android

A lightweight Wordle-style word guessing game for Android, written in Java.

## Features

- Wordle-style five-letter word guessing
- Simple mode with eight attempts
- Normal mode with six attempts
- Hard mode with letter reuse and yellow-letter placement rules
- Random word mode or daily challenge mode
- On-screen keyboard and system keyboard input
- Theme switching
- Game statistics

## Requirements

- Android Studio or AndroidIDE
- Android SDK platform 33
- Android Build Tools 33.0.0
- Minimum Android version: Android 4.4 (API 19)

## Build

Open the project in Android Studio or AndroidIDE and build the `app` module.

From a local Gradle installation, the usual command is:

```bash
gradle assembleDebug
```

The generated debug APK is placed under:

```text
app/build/outputs/apk/debug/
```

## Project Structure

```text
app/src/main/java/com/example/wordle/  Java source code
app/src/main/res/                       Android resources and layouts
app/src/main/assets/                    Word lists and translations
```

## Package

```text
com.example.wordle
```

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE).
