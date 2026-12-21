/* Ghz Tuner audio converter: reads any file FFmpeg knows (audio or video), keeps only the sound.
   If the sound is already in a format the phone's player handles, it is copied as is into a
   plain audio file (fast, no quality loss); otherwise it is decoded and re-encoded as AAC (.m4a).
   Bytes come from JS through js_read (synchronous, in a worker) and go out through js_write. */
#include <libavformat/avformat.h>
#include <libavcodec/avcodec.h>
#include <libswresample/swresample.h>
#include <libavutil/audio_fifo.h>
#include <libavutil/opt.h>
#include <emscripten.h>
#include <stdio.h>
#include <string.h>

EM_JS(int, js_read, (double off, uint8_t *buf, int len), { return Module.readAt(off, buf, len); });
EM_JS(void, js_write, (double off, const uint8_t *buf, int len), { Module.writeAt(off, buf, len); });
EM_JS(void, js_info, (const char *s), { Module.info(UTF8ToString(s)); });
EM_JS(int, js_progress, (double t), { return Module.progress(t) ? 1 : 0; });
EM_JS(void, js_log, (const char *s), { Module.log && Module.log(UTF8ToString(s)); });

static double in_size, in_pos, out_pos;

static int rd(void *o, uint8_t *buf, int n) {
  double left = in_size - in_pos; if (left <= 0) return AVERROR_EOF;
  if (n > left) n = (int)left;
  int got = js_read(in_pos, buf, n);
  if (got < 0) return AVERROR(EIO);
  if (got == 0) return AVERROR_EOF;
  in_pos += got; return got;
}
static int64_t sk(void *o, int64_t off, int wh) {
  wh &= ~AVSEEK_FORCE;
  if (wh == AVSEEK_SIZE) return (int64_t)in_size;
  double p = wh == SEEK_SET ? off : wh == SEEK_CUR ? in_pos + off : wh == SEEK_END ? in_size + off : -1;
  if (p < 0) return -1; in_pos = p; return (int64_t)p;
}
static int wr(void *o, const uint8_t *buf, int n) { js_write(out_pos, buf, n); out_pos += n; return n; }
static int64_t osk(void *o, int64_t off, int wh) {
  wh &= ~AVSEEK_FORCE;
  if (wh == AVSEEK_SIZE) return -1;
  double p = wh == SEEK_SET ? off : wh == SEEK_CUR ? out_pos + off : -1;
  if (p < 0) return -1; out_pos = p; return (int64_t)p;
}
static void logcb(void *a, int lvl, const char *fmt, va_list vl) {
  if (lvl > AV_LOG_ERROR) return;
  char b[512]; vsnprintf(b, sizeof b, fmt, vl); js_log(b);
}

static AVFormatContext *ic;
static AVIOContext *ipb;
static int ai = -1;

static void close_in(void) {
  if (ic) avformat_close_input(&ic);
  if (ipb) { av_freep(&ipb->buffer); avio_context_free(&ipb); }
  ai = -1;
}

/* open the file and report what is in it as JSON; returns 0 when there is a sound track */
EMSCRIPTEN_KEEPALIVE int ghz_open(double size) {
  close_in(); av_log_set_callback(logcb);
  in_size = size; in_pos = 0;
  ipb = avio_alloc_context(av_malloc(1 << 18), 1 << 18, 0, NULL, rd, NULL, sk);
  ic = avformat_alloc_context(); ic->pb = ipb;
  int r = avformat_open_input(&ic, NULL, NULL, NULL);
  if (r < 0) { ic = NULL; js_info("{\"err\":\"unknown file type\"}"); return -1; }
  avformat_find_stream_info(ic, NULL);
  int video = 0;
  for (unsigned i = 0; i < ic->nb_streams; i++) {
    AVCodecParameters *p = ic->streams[i]->codecpar;
    if (p->codec_type == AVMEDIA_TYPE_VIDEO && !(ic->streams[i]->disposition & AV_DISPOSITION_ATTACHED_PIC)) video = 1;
  }
  ai = av_find_best_stream(ic, AVMEDIA_TYPE_AUDIO, -1, -1, NULL, 0);
  char j[700];
  if (ai < 0) { snprintf(j, sizeof j, "{\"err\":\"no sound in this file\",\"fmt\":\"%s\",\"video\":%d}", ic->iformat->name, video); js_info(j); return -2; }
  AVStream *st = ic->streams[ai]; AVCodecParameters *p = st->codecpar;
  double dur = ic->duration > 0 ? ic->duration / (double)AV_TIME_BASE : st->duration > 0 ? st->duration * av_q2d(st->time_base) : 0;
  const AVCodecDescriptor *d = avcodec_descriptor_get(p->codec_id);
  snprintf(j, sizeof j, "{\"fmt\":\"%s\",\"codec\":\"%s\",\"profile\":%d,\"dur\":%.3f,\"rate\":%d,\"ch\":%d,\"bits\":%lld,\"video\":%d,\"streams\":%u,\"dec\":%d}",
    ic->iformat->name, d ? d->name : "?", p->profile, dur, p->sample_rate, p->ch_layout.nb_channels, (long long)p->bit_rate, video, ic->nb_streams,
    avcodec_find_decoder(p->codec_id) ? 1 : 0);
  js_info(j);
  return 0;
}

static AVFormatContext *oc;
static AVIOContext *opb;
static AVStream *ost;
static double last_rep;

static int open_out(const char *muxer) {
  out_pos = 0;
  if (avformat_alloc_output_context2(&oc, NULL, muxer, NULL) < 0) return -1;
  opb = avio_alloc_context(av_malloc(1 << 16), 1 << 16, 1, NULL, NULL, wr, osk);
  opb->seekable = AVIO_SEEKABLE_NORMAL;
  oc->pb = opb;
  ost = avformat_new_stream(oc, NULL);
  return ost ? 0 : -1;
}
static void close_out(void) {
  if (oc) { avformat_free_context(oc); oc = NULL; }
  if (opb) { avio_flush(opb); av_freep(&opb->buffer); avio_context_free(&opb); }
}
static int tick(int64_t pts, AVRational tb) {
  if (pts == AV_NOPTS_VALUE) return 0;
  double t = pts * av_q2d(tb);
  if (t - last_rep < 2 && t >= last_rep) return 0;
  last_rep = t; return js_progress(t);
}

/* copy the sound packets unchanged into muxer (mp3 / ipod / flac / webm) */
static int do_copy(const char *muxer) {
  AVStream *is = ic->streams[ai];
  if (open_out(muxer) < 0) return -10;
  avcodec_parameters_copy(ost->codecpar, is->codecpar);
  ost->codecpar->codec_tag = 0; ost->time_base = is->time_base;
  if (avformat_write_header(oc, NULL) < 0) { close_out(); return -11; }
  AVPacket *pk = av_packet_alloc(); int64_t first = AV_NOPTS_VALUE; int r = 0, n = 0;
  while (av_read_frame(ic, pk) >= 0) {
    if (pk->stream_index != ai) { av_packet_unref(pk); continue; }
    if (first == AV_NOPTS_VALUE) first = pk->dts != AV_NOPTS_VALUE ? pk->dts : pk->pts != AV_NOPTS_VALUE ? pk->pts : 0;
    if (tick(pk->pts, is->time_base)) { r = -99; av_packet_unref(pk); break; }
    if (pk->pts != AV_NOPTS_VALUE) pk->pts -= first;
    if (pk->dts != AV_NOPTS_VALUE) pk->dts -= first;
    av_packet_rescale_ts(pk, is->time_base, ost->time_base);
    pk->stream_index = 0; pk->pos = -1;
    if (av_interleaved_write_frame(oc, pk) >= 0) n++;
    av_packet_unref(pk);
  }
  av_packet_free(&pk);
  if (r == 0) { if (av_write_trailer(oc) < 0 || !n) r = -12; }
  close_out();
  return r;
}

/* decode whatever it is and encode AAC into .m4a */
static int do_aac(int kbps) {
  AVStream *is = ic->streams[ai];
  const AVCodec *dc = avcodec_find_decoder(is->codecpar->codec_id);
  if (!dc) return -20;
  AVCodecContext *dec = avcodec_alloc_context3(dc);
  avcodec_parameters_to_context(dec, is->codecpar);
  dec->pkt_timebase = is->time_base;
  if (avcodec_open2(dec, dc, NULL) < 0) { avcodec_free_context(&dec); return -21; }
  const AVCodec *ec = avcodec_find_encoder(AV_CODEC_ID_AAC);
  AVCodecContext *enc = avcodec_alloc_context3(ec);
  static const int rates[] = { 96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 0 };
  int sr = dec->sample_rate, ok = 0;
  for (int i = 0; rates[i]; i++) if (rates[i] == sr) ok = 1;
  if (!ok) sr = sr > 48000 ? 48000 : sr >= 44100 ? 44100 : sr >= 32000 ? 32000 : sr >= 22050 ? 22050 : sr >= 16000 ? 16000 : 8000;
  if (sr > 48000) sr = 48000;
  enc->sample_rate = sr; enc->sample_fmt = AV_SAMPLE_FMT_FLTP; enc->time_base = (AVRational){ 1, sr };
  int ich = dec->ch_layout.nb_channels > 0 ? dec->ch_layout.nb_channels : 2;
  if (dec->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC || dec->ch_layout.nb_channels == 0) { av_channel_layout_uninit(&dec->ch_layout); av_channel_layout_default(&dec->ch_layout, ich); }
  av_channel_layout_default(&enc->ch_layout, ich >= 2 ? 2 : 1);
  enc->bit_rate = (int64_t)kbps * 1000 * (ich >= 2 ? 1 : 0.6);
  if (open_out("ipod") < 0) { avcodec_free_context(&dec); avcodec_free_context(&enc); return -22; }
  if (oc->oformat->flags & AVFMT_GLOBALHEADER) enc->flags |= AV_CODEC_FLAG_GLOBAL_HEADER;
  av_opt_set(enc->priv_data, "aac_coder", "fast", 0);
  if (avcodec_open2(enc, ec, NULL) < 0) { close_out(); avcodec_free_context(&dec); avcodec_free_context(&enc); return -23; }
  avcodec_parameters_from_context(ost->codecpar, enc); ost->time_base = enc->time_base;
  if (avformat_write_header(oc, NULL) < 0) { close_out(); avcodec_free_context(&dec); avcodec_free_context(&enc); return -24; }
  SwrContext *swr = NULL; int swr_in_rate = 0, swr_in_fmt = -1; AVChannelLayout swr_in_ch = { 0 };
  AVAudioFifo *fifo = av_audio_fifo_alloc(AV_SAMPLE_FMT_FLTP, enc->ch_layout.nb_channels, 4096);
  AVFrame *fr = av_frame_alloc(), *ef = av_frame_alloc();
  AVPacket *pk = av_packet_alloc(), *op = av_packet_alloc();
  int64_t outs = 0; int r = 0, fs = enc->frame_size > 0 ? enc->frame_size : 1024;
  uint8_t **cv = NULL; int cvcap = 0;

  #define DRAIN() while ((r2 = avcodec_receive_packet(enc, op)) == 0) { av_packet_rescale_ts(op, enc->time_base, ost->time_base); op->stream_index = 0; av_interleaved_write_frame(oc, op); }
  #define PUSH(flush) { while (av_audio_fifo_size(fifo) >= fs || ((flush) && av_audio_fifo_size(fifo) > 0)) { int n = av_audio_fifo_size(fifo) < fs ? av_audio_fifo_size(fifo) : fs; \
      ef->nb_samples = n; ef->format = enc->sample_fmt; ef->sample_rate = enc->sample_rate; av_channel_layout_copy(&ef->ch_layout, &enc->ch_layout); \
      av_frame_get_buffer(ef, 0); av_audio_fifo_read(fifo, (void **)ef->data, n); ef->pts = outs; outs += n; \
      int r2 = avcodec_send_frame(enc, ef); av_frame_unref(ef); if (r2 >= 0) { DRAIN() } } }
  int eof = 0;
  while (!r) {
    int g = eof ? 0 : av_read_frame(ic, pk);
    if (g < 0) { eof = 1; avcodec_send_packet(dec, NULL); }
    else if (!eof) {
      if (pk->stream_index != ai) { av_packet_unref(pk); continue; }
      if (tick(pk->pts, is->time_base)) { r = -99; av_packet_unref(pk); break; }
      avcodec_send_packet(dec, pk); av_packet_unref(pk);   /* a broken packet is skipped */
    }
    int d;
    while ((d = avcodec_receive_frame(dec, fr)) == 0) {
      if (fr->ch_layout.order == AV_CHANNEL_ORDER_UNSPEC || fr->ch_layout.nb_channels == 0) { int c = fr->ch_layout.nb_channels ? fr->ch_layout.nb_channels : ich; av_channel_layout_uninit(&fr->ch_layout); av_channel_layout_default(&fr->ch_layout, c); }
      if (!swr || fr->sample_rate != swr_in_rate || fr->format != swr_in_fmt || av_channel_layout_compare(&fr->ch_layout, &swr_in_ch)) {
        if (swr) { PUSH(0) swr_free(&swr); }
        if (swr_alloc_set_opts2(&swr, &enc->ch_layout, enc->sample_fmt, enc->sample_rate, &fr->ch_layout, fr->format, fr->sample_rate, 0, NULL) < 0 || swr_init(swr) < 0) { r = -25; break; }
        swr_in_rate = fr->sample_rate; swr_in_fmt = fr->format; av_channel_layout_uninit(&swr_in_ch); av_channel_layout_copy(&swr_in_ch, &fr->ch_layout);
      }
      int max = swr_get_out_samples(swr, fr->nb_samples);
      if (max > cvcap) { if (cv) { av_freep(&cv[0]); av_freep(&cv); } av_samples_alloc_array_and_samples(&cv, NULL, enc->ch_layout.nb_channels, max, enc->sample_fmt, 0); cvcap = max; }
      int got = swr_convert(swr, cv, max, (const uint8_t **)fr->extended_data, fr->nb_samples);
      if (got > 0) av_audio_fifo_write(fifo, (void **)cv, got);
      av_frame_unref(fr);
      PUSH(0)
    }
    if (eof && (d == AVERROR_EOF || d < 0)) break;
  }
  if (!r) {
    if (swr) { int max = swr_get_out_samples(swr, 0); if (max > 0) { if (max > cvcap) { if (cv) { av_freep(&cv[0]); av_freep(&cv); } av_samples_alloc_array_and_samples(&cv, NULL, enc->ch_layout.nb_channels, max, enc->sample_fmt, 0); cvcap = max; }
      int got = swr_convert(swr, cv, max, NULL, 0); if (got > 0) av_audio_fifo_write(fifo, (void **)cv, got); } }
    PUSH(1)
    avcodec_send_frame(enc, NULL); { int r2; DRAIN() }
    if (!outs) r = -26;
    else if (av_write_trailer(oc) < 0) r = -27;
  }
  if (cv) { av_freep(&cv[0]); av_freep(&cv); }
  av_packet_free(&pk); av_packet_free(&op); av_frame_free(&fr); av_frame_free(&ef);
  av_audio_fifo_free(fifo); swr_free(&swr); av_channel_layout_uninit(&swr_in_ch);
  avcodec_free_context(&dec); avcodec_free_context(&enc); close_out();
  if (!r) { char j[120]; snprintf(j, sizeof j, "{\"out\":%.3f}", outs / (double)sr); js_info(j); }
  return r;
}

/* how: 1 copy into muxer name, 2 AAC. Run after ghz_open. */
EMSCRIPTEN_KEEPALIVE int ghz_copy(const char *muxer) {
  if (!ic || ai < 0) return -1;
  last_rep = -10;
  for (unsigned i = 0; i < ic->nb_streams; i++) ic->streams[i]->discard = (int)i == ai ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
  return do_copy(muxer);
}
EMSCRIPTEN_KEEPALIVE int ghz_aac(int kbps) {
  if (!ic || ai < 0) return -1;
  last_rep = -10;
  for (unsigned i = 0; i < ic->nb_streams; i++) ic->streams[i]->discard = (int)i == ai ? AVDISCARD_DEFAULT : AVDISCARD_ALL;
  return do_aac(kbps);
}
EMSCRIPTEN_KEEPALIVE void ghz_close(void) { close_in(); }
