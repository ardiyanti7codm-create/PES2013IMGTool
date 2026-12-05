PES 2013 IMG TOOL - BUILD APK

Proyek ini adalah sumber aplikasi Android, belum berupa APK.

CARA MEMBUAT APK TANPA PC (melalui GitHub):
1. Ekstrak ZIP ini di HP.
2. Buat repository baru di github.com (akun GitHub diperlukan).
3. Upload seluruh ISI folder PES2013IMGTool ke repository, termasuk folder .github.
   Pastikan file .github/workflows/build-apk.yml ikut ter-upload.
4. Buka tab Actions di repository.
5. Pilih workflow "Build Android APK", lalu tekan Run workflow.
   Workflow juga berjalan otomatis setelah push ke branch main.
6. Tunggu sampai selesai (centang hijau).
7. Buka hasil run, bagian Artifacts, unduh
   PES2013-IMG-Tool-debug.zip.
8. Ekstrak file tersebut dan instal app-debug.apk di Android.

Catatan:
- Perlu akun GitHub dan koneksi internet.
- APK debug untuk uji coba, belum ditandatangani sebagai rilis Play Store.
- Aplikasi saat ini mengekstrak satu indeks BIN dari AFS IMG.
- IMG asli tidak dimodifikasi.
- Jangan hapus atau timpa IMG asli.
