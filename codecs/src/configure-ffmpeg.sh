source "${EMSDK:-emsdk}/emsdk_env.sh" >/dev/null 2>&1
cd "${FFMPEG_SRC:-ffmpeg}"
emconfigure ./configure --target-os=none --arch=x86_32 --enable-cross-compile --disable-x86asm --disable-inline-asm --disable-asm \
 --disable-stripping --disable-programs --disable-doc --disable-debug --disable-runtime-cpudetect --disable-autodetect \
 --disable-pthreads --disable-w32threads --disable-os2threads --disable-network \
 --disable-everything --disable-avdevice --disable-swscale --disable-avfilter --disable-postproc \
 --enable-decoder=$(cat "$(dirname "$0")/adec.list") \
 --enable-demuxers --disable-demuxer=image2,image2pipe,image_bmp_pipe,image_cri_pipe,image_dds_pipe,image_dpx_pipe,image_exr_pipe,image_gem_pipe,image_gif_pipe,image_hdr_pipe,image_j2k_pipe,image_jpeg_pipe,image_jpegls_pipe,image_jpegxl_pipe,image_pam_pipe,image_pbm_pipe,image_pcx_pipe,image_pfm_pipe,image_pgm_pipe,image_pgmyuv_pipe,image_pgx_pipe,image_phm_pipe,image_photocd_pipe,image_pictor_pipe,image_png_pipe,image_ppm_pipe,image_psd_pipe,image_qdraw_pipe,image_qoi_pipe,image_sgi_pipe,image_sunrast_pipe,image_svg_pipe,image_tiff_pipe,image_vbn_pipe,image_webp_pipe,image_xbm_pipe,image_xpm_pipe,image_xwd_pipe,concat,dash,hls,imf \
 --enable-parser=aac,aac_latm,ac3,adx,amr,cook,dca,dolby_e,flac,ftr,g723_1,g729,gsm,misc4,mlp,mpegaudio,opus,sbc,sipr,tak,vorbis,xma,dvaudio \
 --enable-encoder=aac --enable-muxer=ipod,mp4,mp3,flac,ogg,webm,matroska --enable-bsf=aac_adtstoasc,mp3_header_decompress \
 --enable-protocol=file \
 --cc=emcc --cxx=em++ --ar=emar --ranlib=emranlib --nm=emnm \
 --extra-cflags="-O3" --extra-ldflags="-O3" --prefix="${FFMPEG_OUT:-$PWD/../out}"
