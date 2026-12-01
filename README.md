<p align="center">
  <img src="app_pojavlauncher/src/main/assets/morphyz.png" width="128" height="128" alt="Morphyz Launcher logo" />
</p>

<h1 align="center">Morphyz Launcher</h1>

<p align="center">
  <b>Minecraft: Java Edition Launcher for Android — built for Minecraft 26.3, OpenJDK 25, SDL3 &amp; RenderPearl</b>
</p>

---

## Overview

**Morphyz Launcher** (`dev.morphyz.launcher`) is a clean, open-source Android launcher for **Minecraft: Java Edition**, engineered from the actively maintained LGPL-3.0 upstream (`AngelAuraMC/Amethyst-Android` `v3_openjdk` / `PojavLauncher`) with dedicated fixes and features for modern Minecraft 26.x releases on Adreno & ARM64 devices:

* **Minecraft 26.3 + OpenJDK 25 + LWJGL 3.4.1 (SDL3) Support**
  * Bytecode-level `methods_injector_agent` (`GlBackendLoadLibraryInjector`) neutralizes `GlBackend.loadLibrary()` and `VulkanBackend.loadLibrary()` pointer-identity false positives across translation layers.
  * Intercepts and logs every `SDL_GL_SetAttribute(attr, val)` call in `GlBackend.createWindow()`, automatically stripping `SDL_GL_CONTEXT_FORWARD_COMPATIBLE_FLAG` (`0x0002`) on OpenGL ES-backed renderers (fixing `eglCreateContext` `EGL_BAD_ATTRIBUTE`) while preserving full Desktop OpenGL Core profiles on **Mesa Kopper Zink** (`libEGL_mesa.so` + Turnip).
  * Seamless **Sodium 0.9.4+** & **Fabric Loader 0.20.1+** support alongside `MioLibPatcher`.
* **Crash Diagnostics & In-App Log Viewer**
  * Captures Android 11+ `ApplicationExitInfo` native crash/signal/LMKD diagnostics (`latest-exit-diagnostics.txt`), preserves `previouslog.txt` across launches, prints primary `CrashReport` throwables directly into `latestlog.txt`, and provides a one-tap **View Logs & Diagnostics** viewer with deterministic crash triage.
* **Offline Accounts + Localhost Yggdrasil Skin & Cape Studio**
  * Full offline/local account creation + custom 64×64 / 64×32 PNG skins (Steve & Slim Alex) and capes via a 100% local `127.0.0.1` Yggdrasil bridge (`authlib-injector`) with zero external network dependencies.
* **Real Swap-Boundary FPS HUD & Boot Console**
  * Counts real frames across `pojavSwapBuffers()`, `SDL_GL_SwapWindow()`, and `vkQueuePresentKHR()` — driving both the custom-controls `FPS` widget, top-right FPS HUD, and auto-dismissing boot log console.
* **Built-In Modrinth Browser**
  * Search and install Mods, Shaders, and Resource Packs directly inside the Profile Editor, filtered automatically for your profile's Minecraft version and mod loader.

## Building

Morphyz Launcher builds automatically via GitHub Actions (`.github/workflows/android.yml`), which downloads the multi-arch OpenJDK runtime components, runs `scripts/languagelist_updater.sh`, compiles NDK + Gradle modules, and produces signed APKs.

Locally (with JDK 21 and Android SDK + NDK `27.3.13750724`):

```bash
git submodule update --init --recursive
bash scripts/languagelist_updater.sh
./gradlew :app_pojavlauncher:assembleDebug
```

## License & Upstream Credits

**Morphyz Launcher** is free software licensed under the **[GNU Lesser General Public License v3.0 (LGPL-3.0)](LICENSE)**.

Built with gratitude upon:
* **[AngelAuraMC / Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)** (LGPL-3.0)
* **[PojavLauncherTeam / PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher)** (LGPL-3.0) & **[Boardwalk](https://github.com/zhuowei/Boardwalk)**
* **OpenJDK Mobile**, **LWJGL 3**, **SDL3**, **Mesa 3D / Zink / Turnip**, **MobileGlues**, **ByteHook**, **ObjectWeb ASM**, **Javassist**, and **authlib-injector**.
