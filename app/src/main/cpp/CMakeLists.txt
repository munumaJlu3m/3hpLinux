cmake_minimum_required(VERSION 3.22.1)
project(nativebridges C)

add_library(ptybridge SHARED pty_bridge.c)
target_compile_options(ptybridge PRIVATE -O2 -Wall -Wextra)
target_link_libraries(ptybridge log)

add_library(audiobridge SHARED audio_bridge.c)
target_compile_options(audiobridge PRIVATE -O2 -Wall -Wextra)
target_link_libraries(audiobridge aaudio log)
