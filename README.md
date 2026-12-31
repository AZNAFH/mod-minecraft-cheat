# Autonoma AI — Fabric Automation Mod (Minecraft 26.3)

Mod otomasi client-side tanpa command untuk Minecraft Java Edition (single-player atau server pribadi yang mengizinkan otomasi).

## Fitur Utama
- **Zero-Command Visual GUI (`Right Shift` / `U`)**: 6 tab lengkap (Dashboard & Preset 1-Klik, Mining & Quarry, Grinding & Farming, Storage & Auto-Dump, Villager Trading, Humanization & Safety).
- **Crosshair Raytrace Tagging (`G`)**: Tandai Chest Simpan, Chest Suplai, Drop Zone/Lava, Pos1/Pos2, dan Villager langsung dari pandangan kursor.
- **Mesin Gerakan Alami**: Async 3D A* Pathfinding di background thread, Spring-Damper + Bezier camera dengan GCD quantization & micro look-around, KeyBinding input driver, dan Gaussian jitter timer.
- **HFSM & Anti-Stuck Bertingkat**: `EMERGENCY_SAFETY` -> `INVENTORY_MANAGEMENT` -> `TASK_CHAIN_CONTROLLER` -> `ACTIVE_TASK` -> `NAVIGATION` & `IDLE`.
- **Auto Survival Safeguard**: Auto-Eat bergizi, Durability Guard, Auto-Light torch, deteksi lava/air di balik blok, Auto-Pause saat menerima damage atau pemain mendekat, Panic Button (`F8`), Manual Override otomatis.
- **3D World Overlay (`F9`) & HUD Ringkas**: Garis rute transparan, highlight kotak berwarna untuk seluruh titik terdaftar, serta HUD status + progres target.
- **Auto-Save Per Dunia/Server**: Tersimpan di `config/autonoma/`. Bahasa default `id_id` (Bahasa Indonesia) + `en_us`.

## Catatan Verifikasi Versi & Mapping (Offline Environment)
Buka `gradle.properties` dan periksa baris bertanda `# UNVERIFIED_OFFLINE`:
- `loader_version`, `fabric_version`, `loom_version`, `yarn_mappings`, dan `java_version`.
- Jika rilis Minecraft 26.3 pada toolchain Fabric Anda menggunakan mapping resmi unobfuscated (tanpa Yarn): ubah plugin Gradle di `build.gradle` menjadi `'net.fabricmc.fabric-loom'`, hapus baris `mappings`, ubah `modImplementation` ke `implementation`, dan sesuaikan nama paket/kelas Mojang bila diperlukan. (Catatan: Proyek ini sengaja tidak memakai mixin bytecode rapuh agar portabel.)

## Cara Build `.jar`
- **GitHub Actions (Otomatis)**: Push folder ini ke repository GitHub -> buka tab **Actions** -> jalankan *Build Autonoma Fabric Mod* -> download artifact `autonoma-fabric-26.3-jar`.
- **Windows**: Klik ganda `build.bat` (hasil akhir ada di `dist\`).
- **Linux/macOS**: Jalankan `./build.sh` (hasil akhir ada di `dist/`).
