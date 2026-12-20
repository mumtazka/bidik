# Riwayat 1.0.0

Dokumen ini merekam model lama. Untuk model 1.1.0 lihat RANK8.md.

# Model dan evaluasi

Checkpoint [LiveCompose](https://huggingface.co/LiveCompose/Adacrop-MNV3-Distilled) hanya diperiksa ukuran dan SHA-256. [common.py](https://huggingface.co/LiveCompose/Adacrop-MNV3-Distilled/blob/main/common.py) memperlihatkan resize dan ToTensor serta bbox sigmoid. [Quickstart](https://github.com/LiveCompose/LiveCompose/blob/main/QUICKSTART.md) mendeskripsikan distilasi. [Kartu data](https://huggingface.co/datasets/LiveCompose/LiveCompose-outpainted) membatasi pemakaian. Hubungan seluruh data dengan turunan dan izin kode belum dibuktikan. Model tidak dideserialisasi, dijalankan atau dikemas. Paritas ONNX, INT8, ORT dan pengujian perangkat belum berjalan. Minta bukti izin sebelum melanjutkan riset model tersebut.

## Ranker mandiri

Jalankan setelah build frame-cli. Gunakan JSONL dengan scene_id, family opsional untuk grup foto sejenis, photographer_group, file, requested_ratio dalam bentuk 4:3, crop_i dan crop_j berupa array xyxy ternormalisasi tegak sesuai rasio, subject opsional, preference i/j/tie dan rights_id. Gunakan foto berizin dan tinjau sendiri bukti hak. rights.json memetakan rights_id ke daftar SHA-256 foto yang diizinkan. Pemeriksaan hash tidak membuktikan izin hukum.

```sh
python3 tools/train.py --pairs pairs.jsonl --rights rights.json --out ranker.json
target/release/frame-cli --input sample.png --ratio 4:3 --model ranker.json --json result.json
```

Split grup fotografer deterministik 80/10/10. Tolak kebocoran ID adegan, family dan hash identik antargrup. Urutan fitur versi 1 disimpan dalam manifest. Loss logistik atas selisih skor, kuadrat untuk seri. Model uji sintetis hanya membuktikan jalur data. Untuk eksperimen berizin, masukkan ranker.json khusus ke app/src/research/assets dan tambahkan linear.research_sha256 yang cocok di models/manifest.json. Jalankan ./gradlew assembleResearch. Berkas yang hilang atau invalid menyebabkan fallback. Jangan memindahkan model uji ke produksi.

## Studi buta

Siapkan 150–250 adegan independen dan 3 penilai. Render tiap pasangan PNG berdimensi sama tanpa EXIF. Gunakan tools/scenes.csv dalam folder studi terpisah. Jalankan python3 /path/tools/blind.py prepare scenes.csv. Simpan private-key.csv terpisah. Berikan gambar bernomor dan votes.csv ke penilai. Gabungkan suara A/B/tie beserta ID penilai unik. Jalankan python3 /path/tools/blind.py score votes.csv. Laporkan seri dan interval bootstrap per adegan tiap kategori. Audit pemotongan subjek dan penurunan mutu per kategori. Angka 60% kemenangan nonseri adalah target penelitian.
