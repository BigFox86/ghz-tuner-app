source "${EMSDK:-emsdk}/emsdk_env.sh" >/dev/null 2>&1
emcc conv.c -O3 -I"${FFMPEG_OUT:-out}/include" -L"${FFMPEG_OUT:-out}/lib" -lavformat -lavcodec -lswresample -lavutil -lm \
 -sMODULARIZE=1 -sEXPORT_NAME=GhzConv -sALLOW_MEMORY_GROWTH=1 -sMAXIMUM_MEMORY=2gb -sENVIRONMENT=$1 -sFILESYSTEM=0 -sSTACK_SIZE=1mb -sINITIAL_MEMORY=64mb \
 -sEXPORTED_FUNCTIONS=_ghz_open,_ghz_copy,_ghz_aac,_ghz_close,_malloc,_free -sEXPORTED_RUNTIME_METHODS=HEAPU8,UTF8ToString,stringToNewUTF8 \
 -o $2
