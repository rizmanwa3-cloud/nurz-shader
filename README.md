# NURZ Light

Mod client NeoForge 1.21.1: **bayangan obor** dan **cahaya berwarna** yang ringan.

## Pasang
1. Unduh `.jar` terbaru dari halaman **Releases**.
2. Taruh di folder `mods` (NeoForge 1.21.1). Tidak perlu di server.
3. Matikan shader pack Iris saat memakai mod ini.

Tombol **K** menyalakan/mematikan efek. Pengaturan ada di menu Mods > NURZ Light > Config.

## Cara kerja
- Dunia di sekitar pemain (48x32x48 blok) disalin sedikit demi sedikit tiap tick.
- Kalau ada yang berubah, cahaya dan bayangan dihitung ulang di thread latar.
- GPU hanya menjalankan satu pass layar penuh. Tanpa mixin.

## Batasan versi 0.1
- Bayangan hanya dari blok padat penuh. Entity, slab, dan tangga belum membuat bayangan.
- Perubahan blok terlihat setelah sekitar setengah detik.
- Matahari, langit, dan obor di tangan belum dikerjakan.
