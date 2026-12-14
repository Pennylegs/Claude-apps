if(NOT TARGET oboe::oboe)
add_library(oboe::oboe SHARED IMPORTED)
set_target_properties(oboe::oboe PROPERTIES
    IMPORTED_LOCATION "/root/.gradle/caches/9.9.4/transforms/1d183cca3d4e965eab53a122abd9e895/transformed/oboe-1.11.2/prefab/modules/oboe/libs/android.armeabi-v7a/liboboe.so"
    INTERFACE_INCLUDE_DIRECTORIES "/root/.gradle/caches/9.9.4/transforms/1d183cca3d4e965eab53a122abd9e895/transformed/oboe-1.11.2/prefab/modules/oboe/include"
    INTERFACE_LINK_LIBRARIES ""
)
endif()

