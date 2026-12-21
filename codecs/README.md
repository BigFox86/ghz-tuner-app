# Sound converter (v612)

The app plays MP3, AAC/M4A, FLAC, OGG/Opus and WAV with the phone's own player. For everything else it uses
`ghzconv.wasm`, a small sound-only build of [FFmpeg](https://ffmpeg.org) 7.1 (LGPL 2.1 or later), run in
`conv-worker.js`:

- **Video files** (MP4, MKV, MOV, AVI, WebM, WMV, FLV, 3GP, TS, MPG...): only the sound is kept, in its own audio
  file. When the phone can already play that sound (AAC, MP3, Opus, Vorbis, FLAC) it is copied as is, which is
  quick and loses nothing; otherwise (AC3, DTS, WMA...) it is converted to AAC. Playback then never reads or
  decodes the picture.
- **Other sound files** the phone can't play (WMA, AIFF, ALAC, AC3/E-AC3, DTS, TrueHD, APE, WavPack, TTA, MP2,
  AMR, Musepack, DSD...) are converted once to AAC 192 kbps (.m4a).

In the Android app the converted file is kept in Documents > Ghz Tuner > Converted tracks; on the web it is
saved with the app's other tracks.

## Building

`src/conv.c` is the converter program. `src/configure-ffmpeg.sh` configures FFmpeg n7.1 for Emscripten (audio
decoders, all demuxers except image ones, AAC encoder, mp4/mp3/flac/webm muxers, no GPL parts), then
`make install`, then `src/build-wasm.sh worker web/ghzconv.js` links `ghzconv.js` + `ghzconv.wasm`.
FFmpeg source: https://github.com/FFmpeg/FFmpeg/tree/n7.1. License: `src/COPYING.LGPLv2.1`.
