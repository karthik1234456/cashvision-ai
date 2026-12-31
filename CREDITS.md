# Credits & Licenses (Phase 11)

See [DATASETS.md](DATASETS.md) for full dataset notes, image counts, and the commercial-use warning regarding COCO NC images and DTD.

## Training Datasets
1. **Indian Currency Dataset (`48ympv8jjf/2`) — CC BY 4.0**
   - Authors: Venkataramana Veeramsetty, Gaurav Singal, and Tapas Badal
   - URL: https://data.mendeley.com/datasets/48ympv8jjf/2
   - Changes: Sorted into CashVision's 8 classes (`Rs.2000` mapped to `other`), grouped by original base filename to prevent split leakage, center-cropped/resized to RGB for MobileNetV3-Small training.

2. **Dataset of Indian (Rupees) and Thai (Baht) Banknotes with Annotations (`2kfz5yc7pt`) — CC BY 4.0**
   - Authors: Vidula Meshram, Kailas Patil, Pornpat Thamkrongart, and Prawit Chumchu (2021)
   - DOI: `10.17632/2kfz5yc7pt.1` — https://data.mendeley.com/datasets/2kfz5yc7pt
   - Changes: Used Indian banknotes only (old + new combined, `INDIA2000` mapped to `other`); ignored Thai banknotes and `.txt` YOLO labels; center-cropped/resized for MobileNetV3-Small training.

3. **Indian Currency Dataset (`8ckhkssyn3` version 1) — CC BY 4.0**
   - Authors: Ujjwal Kadam, Arvind Meena, Chaudhary Abuzar, and Gaurav Singal (2023)
   - DOI: `10.17632/8ckhkssyn3.1` — https://data.mendeley.com/datasets/8ckhkssyn3/1
   - Changes: Sorted into CashVision's 8 classes (`2000` mapped to `other`), center-cropped/resized for MobileNetV3-Small training.

4. **Microsoft COCO `val2017` (500 curated `"other"` images)**
   - Citation: Tsung-Yi Lin, Michael Maire, Serge Belongie, James Hays, Pietro Perona, Deva Ramanan, Piotr Dollár, and C. Lawrence Zitnick. *"Microsoft COCO: Common Objects in Context."* ECCV, 2014.
   - URL: https://cocodataset.org/
   - Licence: Annotations CC BY 4.0 (COCO Consortium); images owned by Flickr creators under individual CC licences (`344/500` selected carry Non-Commercial restrictions — see `training_data/public_metadata/coco_selected_licenses.csv`).

5. **Describable Textures Dataset (DTD) `r1.0.1` (500 curated `"empty"` images)**
   - Citation: M. Cimpoi, S. Maji, I. Kokkinos, S. Mohamed, and A. Vedaldi. *"Describing Textures in the Wild."* CVPR, 2014.
   - URL: https://www.robots.ox.ac.uk/~vgg/data/dtd/
   - Licence: Released by University of Oxford VGG **for research purposes** (commercial use not explicitly granted).

## Open-Source Software & Frameworks
- **Kotlin**, **Jetpack Compose**, **Navigation 3**, **CameraX**, **Room** — AndroidX / JetBrains (Apache 2.0)
- **LiteRT (`com.google.ai.edge.litert`)** — Google AI Edge (Apache 2.0)
- **ML Kit Text Recognition (`com.google.mlkit:text-recognition` bundled Latin model)** — Google (ML Kit terms; offline OCR, `INTERNET` permission stripped via `tools:node="remove"`)
- **TensorFlow / Keras & MobileNetV3-Small** — Google (Apache 2.0; ImageNet pretrained weights)
- **Google Colab** — training environment
- **Android TalkBack & SpeechRecognizer (on-device)** — Android platform APIs
