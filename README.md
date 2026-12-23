# Java FFI Wrapper for Const-me Whisper

> **There is a successor: [d3dwhisper](https://github.com/littlejlib/d3dwhisper)** ([download](https://github.com/littlejlib/d3dwhisper/releases/latest)).
>
> It needs no `Whisper.dll`. All of it is written in Java (with [j2llvm](https://github.com/j2native/j2llvm) and [j2asm](https://github.com/j2native/j2asm)) and HLSL shaders. It is one exe of 0.36 MB, or a library for JVM programs. It reads NVIDIA's Parakeet models as well as Whisper models, and Parakeet also runs on the processor, without a graphics card.
>
> This project still has things the successor does not: live capture from a microphone, translation into English, and words coloured by confidence. It also runs on processors without AVX2. We have not compared the speed of the two.
>
> This project stays as it is, for those who want to use Const-me's DLL from Java.

Java wrapper for [Const-me/Whisper](https://github.com/Const-me/Whisper) using Java's Foreign Function & Memory API.

## About

This project provides Java bindings to the Const-me Whisper library, which is a Windows-native implementation of OpenAI's Whisper speech recognition model. The Const-me implementation uses DirectCompute for GPU acceleration and is significantly faster than whisper.cpp on Windows systems.

**Credit**: This wrapper depends entirely on [Const-me's Whisper implementation](https://github.com/Const-me/Whisper). All native functionality, optimizations, and the core library belong to that project. This repository only provides Java FFI bindings and a command-line interface.

## Requirements

- Java 25 or higher (Java 21-24 also work but require `--enable-preview` flag)
- Windows 8.1+ (64-bit)
- GPU with Direct3D 11.0 support
- CPU with AVX1 and F16C instructions
- Whisper.dll from [Const-me releases](https://github.com/Const-me/Whisper/releases)
- Whisper model files (GGML format)

## Build

```bash
# Place Whisper.dll in src/main/resources/native/
mvn clean package
```

Output: `target/const-me-whisper-cli.jar`

## CLI Usage

### Model Management

```bash
# List models
java -jar const-me-whisper-cli.jar --list-models

# Add model
java -jar const-me-whisper-cli.jar --add-model medium=C:\path\to\ggml-medium.bin

# Set default
java -jar const-me-whisper-cli.jar --set-default medium
```

### Transcription

```bash
# Basic transcription
java -jar const-me-whisper-cli.jar -m medium audio.mp3

# Plain text (no timestamps)
java -jar const-me-whisper-cli.jar -m medium -f PLAIN_TEXT audio.mp3

# Save to file
java -jar const-me-whisper-cli.jar -m medium -o output.txt audio.mp3

# Copy to clipboard
java -jar const-me-whisper-cli.jar -m medium --copy audio.mp3

# Multiple files
java -jar const-me-whisper-cli.jar -m medium file1.mp3 file2.mp3 file3.mp3

# Disable colors
java -jar const-me-whisper-cli.jar --no-color audio.mp3

# Specify language
java -jar const-me-whisper-cli.jar -l en audio.mp3

# Help
java -jar const-me-whisper-cli.jar --help
```

### Features

- Streaming output: Text appears in real-time during transcription
- Token-level coloring: Words colored by confidence (green >90%, yellow 70-90%, red <70%)
- Auto file naming: `audio.mp3` → `audio.txt`
- Model stays loaded when processing multiple files
- Configuration saved to `%USERPROFILE%/xyz-jphil/const-me-whisper-ffm/`
- DLL auto-extracted from JAR on first run

## Library Usage

Add to Maven dependency:
```xml
<dependency>
    <groupId>xyz.jphil</groupId>
    <artifactId>xyz-jphil-const-me-whisper-ffm</artifactId>
    <version>1.0</version>
</dependency>
```

Run with:
```bash
# Java 25+
java --enable-native-access=ALL-UNNAMED -cp ...

# Java 21-24
java --enable-preview --enable-native-access=ALL-UNNAMED -cp ...
```

### Example: Transcribe File

```java
import xyz.jphil.const_me_whisper.model.*;
import xyz.jphil.const_me_whisper.struct.*;

try (WhisperModel model = WhisperModel.load("ggml-medium.bin");
     TranscriptionContext context = model.createContext()) {

    FullParams params = FullParams.createDefault()
        .withLanguage("en")
        .withCpuThreads(4);

    List<Segment> segments = context.transcribeFile("audio.wav", params);

    for (Segment segment : segments) {
        System.out.println(segment.text());
    }
}
```

### Example: Live Microphone Capture

```java
try (WhisperModel model = WhisperModel.load("ggml-medium.bin");
     TranscriptionContext context = model.createContext()) {

    FullParams params = FullParams.createDefault().withLanguage("en");
    CaptureParams captureParams = CaptureParams.createDefault()
        .withMinDuration(2.0f)
        .withMaxDuration(10.0f);

    context.transcribeLive(
        null,  // default microphone
        params,
        captureParams,
        status -> System.out.println("Status: " + status),
        segments -> segments.forEach(System.out::println)
    );
}
```

## Models

Download GGML models from [Hugging Face](https://huggingface.co/ggerganov/whisper.cpp):

- `ggml-tiny.bin` - 75 MB
- `ggml-base.bin` - 142 MB
- `ggml-small.bin` - 466 MB
- `ggml-medium.bin` - 1.5 GB (recommended)
- `ggml-large.bin` - 2.9 GB

Available as English-only or multilingual variants.

## Configuration

### Transcription Parameters

```java
FullParams params = FullParams.createDefault()
    .withLanguage("en")           // or "auto" for auto-detect
    .withCpuThreads(4)            // encoder threads
    .withTranslate(false)         // translate to English
    .withTokenTimestamps(true);   // token-level timestamps
```

### Capture Parameters

```java
CaptureParams params = CaptureParams.createDefault()
    .withMinDuration(2.0f)        // minimum chunk (seconds)
    .withMaxDuration(10.0f)       // maximum chunk (seconds)
    .withPauseDuration(0.5f)      // pause detection threshold
    .withDropStartSilence(0.5f);  // drop initial silence
```

## Architecture

```
Application Code
    ↓
xyz.jphil.const_me_whisper.model.*    (High-level API)
    ↓
xyz.jphil.const_me_whisper.ffi.*      (FFI bindings)
    ↓
Whisper.dll                            (Const-me native library)
```

## Notes

- Windows-only (DirectCompute requirement)
- Java 25+ recommended (FFM API is standard, no preview flag needed)
- Java 21-24 require `--enable-preview` flag
- Audio decoding handled by Windows Media Foundation
- DLL is bundled in JAR and extracted to user home directory
- CLI and library code are separated for clean dependency usage

## Credits

- **Const-me** - [Whisper Windows implementation](https://github.com/Const-me/Whisper) (native library, all core functionality)
- **ggerganov** - [whisper.cpp](https://github.com/ggerganov/whisper.cpp) (GGML format)
- **OpenAI** - [Whisper model](https://github.com/openai/whisper) (original model)

**Note**: The copyright of `Whisper.dll` belongs to Const-me. This wrapper is provided for convenience. It is the unchanged file from his [release 1.12.0](https://github.com/Const-me/Whisper/releases/tag/1.12.0), under the [Mozilla Public License 2.0](src/main/resources/native/Whisper.dll.LICENSE.txt). Its source code is at [github.com/Const-me/Whisper](https://github.com/Const-me/Whisper/tree/1.12.0).

## License

This wrapper code is provided as-is for personal and educational use. `Whisper.dll` is not part of that: it is under the Mozilla Public License 2.0, see [its licence](src/main/resources/native/Whisper.dll.LICENSE.txt). Refer to the other upstream projects for their respective licenses.
