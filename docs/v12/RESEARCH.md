# Keputusan model dan runtime 1.2

## Kriteria dan batas pengukuran

Urutan keputusan adalah cakupan dan mutu framing, bukti izin bobot, stabilitas saat inferensi, waktu CPU, memori lalu ukuran paket. Angka eksternal di bawah mengikuti definisi sumber. FLOP dan MAC tidak dikonversi satu sama lain. Tanda ? berarti belum diperoleh untuk varian itu. Untuk semua kandidat eksternal, puncak RAM dan latensi CPU di X6833B, paritas operator ekspor, akurasi INT8 dan hak turunan per dataset belum diverifikasi sendiri. Lisensi repositori tidak otomatis melisensikan dataset dan hasil training. Tidak ada klaim bahwa integrasi alternatif mustahil.

| Representasi | Parameter / operasi / ukuran | Integrasi, pelatihan, kendala |
|---|---|---|
| [MobileNetV3 Small](https://docs.pytorch.org/vision/stable/models/generated/torchvision.models.mobilenet_v3_small.html) | 2,54 M / 0,06 GFLOP / 9,8 MB | Kandidat CNN utama. Ambil peta sebelum global pooling, uji depthwise, SE dan h-swish setelah ekspor. Perlu melatih ROI head dan memeriksa hak data asal. |
| [Large](https://docs.pytorch.org/vision/stable/models/generated/torchvision.models.mobilenet_v3_large.html) | 5,48 M / 0,22 GFLOP / 21,1 MB | Fitur lebih lebar. Checkpoint FP32 melewati sasaran model 15 MB. Perlu uji kalibrasi INT8. |
| [EfficientNet Lite0](https://github.com/tensorflow/tpu/blob/master/models/official/efficientnet/lite/README.md) | 4,7 M / 407 M operasi / ? | TFLite terkuantisasi tersedia. Bandingkan biaya konversi operator dan penyalinan antar-runtime. |
| [MobileOne](https://github.com/apple/ml-mobileone) · [RepViT](https://github.com/THU-MIG/RepViT) | bergantung varian | Fusi cabang sebelum ekspor dapat menyederhanakan konvolusi. Evaluasi ulang presisi setelah fusi. Angka iOS tidak mewakili CameraX. |
| [FastViT](https://github.com/apple/ml-fastvit) · [EfficientFormer](https://github.com/snap-research/EfficientFormer) | ? | Potensi konteks jarak jauh. Cek reshape, token mixing dan normalisasi. ONNX tersedia untuk sejumlah varian. Tambahan operator belum terbukti bermanfaat untuk ROI kecil. |
| [MobileCLIP](https://github.com/apple/ml-mobileclip) | ? | Semantik lintas modalitas. Perlu membuktikan lokalisasi spatial, izin checkpoint, konversi setelah reparameterisasi dan manfaat dibanding encoder gambar saja. |
| Rank8 | 128 nilai / 120 MAC per crop / 512 byte FP32 | Rust langsung. Label preferensi lemah. Tetap opsional pada produksi. |
| Vision V2 | 512 nilai / 147.456 MAC bersama + 434 per crop / 2.048 byte FP32 | Map 48×48 dari luma 192², empat proyeksi PCA. Angka mengecualikan pooling, heuristik, JSON dan classifier wajah 69.934 byte. Hanya eksperimen karena hasil [benchmark](../LAB12.md). |

## Framing, data, dan arahan

| Metode | Bukti yang digunakan dan keputusan |
|---|---|
| [GAIC](https://www4.comp.polyu.edu.hk/~cslzhang/paper/CVPR19-GAIC.pdf), [GAICv2](https://arxiv.org/abs/1909.08989), [implementasi](https://github.com/bo-zhang-cs/GAIC-Pytorch) | Ambil prinsip beberapa jawaban per adegan, kumpulkan konteks dalam dan luar. Izinkan beberapa preferensi. Jangan mengimpor label MOS atau checkpoint tanpa peninjauan distribusi. |
| [SAC-Net](https://link.springer.com/article/10.1007/s41095-021-0263-3) dan [GenCrop](https://github.com/jhong93/gencrop) | Gunakan area subjek sebagai batas. Outpainting memerlukan guru atau generator, izin foto dan uji bias artefak tepi. Lisensi BSD kode GenCrop tidak menjawab semua itu. |
| [LiveCompose](https://github.com/LiveCompose/LiveCompose) / [AdaCrop](https://huggingface.co/LiveCompose/Adacrop-MNV3-Distilled) | Distilasi menarik untuk ponsel, tetapi hubungan [dataset outpainted](https://huggingface.co/datasets/LiveCompose/LiveCompose-outpainted) dengan izin model perlu dipastikan. Belum digunakan sebagai teacher. |
| [ProCrop](https://huggingface.co/BWGZK/ProCrop) dan [FrameLite](https://huggingface.co/zlab-sjtu/FrameLite) | Kandidat pembanding untuk penalaran dan rekomendasi framing. Belum ada rantai ekspor dan kuantisasi ARM teruji di repo ini. Evaluasi offline saja setelah audit distribusi. |
| [A2-RL](https://openaccess.thecvf.com/content_cvpr_2018/papers/Li_A2-RL_Aesthetics_Aware_CVPR_2018_paper.pdf) | Kebijakan langkah demi langkah perlu reward estetika dan batas iterasi. Untuk versi ini gunakan pencarian terbatas dan panduan geometri. |
| [NIMA](https://research.google/pubs/nima-neural-image-assessment/) dan [MUSIQ](https://research.google/pubs/musiq-multi-scale-image-quality-transformer/) | Skor kualitas global dapat dipengaruhi noise, ketajaman dan konten. Belum mewakili preferensi crop relatif. Model ringan yang diuji memakai loss pairwise dan hard negatives, bukan klaim MOS. |
| [NanoDet-m](https://github.com/RangiLyu/nanodet) | 0,95 M, 0,72 GFLOP, FP16 1,8 MB. Sumber melaporkan 10,23 ms 4×A76 ncnn. Kandidat general object, memerlukan decode, NMS, verifikasi lisensi checkpoint dan runtime tambahan. |
| [EfficientDet Lite dan MediaPipe](https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector) | Label objek lebih luas. Biaya runtime Android, koordinat rotasi, dan distribusi perlu validasi. |
| [YuNet](https://github.com/opencv/opencv_zoo/tree/main/models/face_detection_yunet), [Haar frontal](https://github.com/opencv/opencv/tree/4.x/data/haarcascades) | YuNet memerlukan CNN dan postprocessing. Haar dapat dibaca langsung di Rust. Pemberitahuan Intel ikut dalam paket. Recall terbatas, gunakan area manual untuk wajah profil dan grup. |
| [U²-Net](https://github.com/xuebinqin/U-2-Net) dan saliency lokal | Mask foreground membantu objek tak dikenal, tetapi belum ada ekspor, izin bobot dan profil inferensi yang tervalidasi. Gradien dan proyeksi lokal tidak mengenali kelas objek. |
| [UNIC](https://github.com/liuxiaoyu1104/UNIC), [Smart Point-and-Shoot](https://mlanthology.org/cvpr/2025/li2025cvpr-smart/), [PhotoFramer](https://zhiyuanyou.github.io/photoframer/), [CPIC](https://github.com/zzqingz/CPIC) | Bedakan crop di dalam foto dari arahan posisi kamera. Sistem saat ini hanya memandu terhadap region terlihat. Tidak menebak objek di luar layar, posisi 3D atau gerakan pengguna. |

## Runtime

Model memakai FP32 native Rust pada scan saja. Tidak perlu runtime kedua atau FFI tensor untuk kepala sekecil ini. [ort](https://github.com/pykeio/ort) mungkin sesuai saat memakai CNN, [tract](https://github.com/sonos/tract) memerlukan uji graph/footprint di target. ORT CPU desktop diuji untuk kepala saja. FP32 dan FP16 mempertahankan argmax 12/12, INT8 hanya 9/12. Karena itu INT8 tidak diaktifkan. Tidak ada pengukuran XNNPACK, tract, NEON spesifik atau peak RAM terisolasi. Hasil lengkap di paket model results.jsonl. Tidak ada evaluasi eksternal berbayar.
