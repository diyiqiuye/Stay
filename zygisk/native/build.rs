use std::env;
use std::path::PathBuf;

fn main() {
    println!("cargo:rerun-if-env-changed=STAY_ANDROID_NDK");
    println!("cargo:rerun-if-env-changed=STAY_ANDROID_API");
    let android = env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("android");
    let manifest = PathBuf::from(env::var_os("CARGO_MANIFEST_DIR").unwrap());
    let root = manifest.parent().unwrap().to_path_buf();
    for source in [
        manifest.join("CMakeLists.txt"),
        manifest.join("src/cpp"),
        root.join("third_party/lsplant/lsplant/src/main/jni"),
        root.join("third_party/xz-embedded/linux"),
        root.join("third_party/xz-embedded/userspace"),
    ] {
        println!("cargo:rerun-if-changed={}", source.display());
    }
    let mut config = cmake::Config::new(&manifest);
    config.generator("Ninja").profile("RelWithDebInfo");
    if android {
        if env::var("TARGET").unwrap() != "aarch64-linux-android" {
            panic!("stay_hook only supports arm64-v8a");
        }
        let ndk = PathBuf::from(
            env::var("STAY_ANDROID_NDK")
                .unwrap_or_else(|_| "C:/Users/QiuYe/android-build/sdk/ndk/30.0.16248370".to_string()),
        );
        let api = env::var("STAY_ANDROID_API").unwrap_or_else(|_| "28".to_string());
        config
            .define(
                "CMAKE_TOOLCHAIN_FILE",
                ndk.join("build/cmake/android.toolchain.cmake"),
            )
            .define("ANDROID_ABI", "arm64-v8a")
            .define("ANDROID_PLATFORM", format!("android-{api}"))
            .define("ANDROID_STL", "c++_static");
        println!(
            "cargo:rerun-if-changed={}",
            root.join("third_party/lsplant/lsplant/src/main/jni").display()
        );
    }
    let install = config.build();
    println!(
        "cargo:rustc-link-search=native={}",
        install.join("lib").display()
    );
    println!("cargo:rustc-link-lib=static=stay_xz");
    if !android {
        return;
    }
    for library in [
        "stay_lsplant_bridge",
        "lsplant_static",
        "dex_builder_static",
        "stay_compiler_rt",
        "c++_static",
        "c++abi",
    ] {
        println!("cargo:rustc-link-lib=static={library}");
    }
    for library in ["log", "z", "dl", "m"] {
        println!("cargo:rustc-link-lib={library}");
    }
    println!("cargo:rustc-link-arg=-Wl,--exclude-libs,ALL");
    println!("cargo:rustc-link-arg=-Wl,--no-undefined");
}
