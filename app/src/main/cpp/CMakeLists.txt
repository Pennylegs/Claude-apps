cmake_minimum_required(VERSION 3.22.1)
project(gurdy LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
find_package(oboe REQUIRED CONFIG)

add_library(gurdy SHARED gurdy_engine.cpp)
target_compile_options(gurdy PRIVATE -O3 -ffast-math -Wall)
target_link_libraries(gurdy oboe::oboe log)
