# 任務目標：設計一個 Android 本地 AI 語音 (TTS/Audio) 模型評測 App
# 技術堆疊：Android 原生 (Kotlin), ONNX Runtime Mobile, Jetpack Compose, Coroutines
 
你是一位精通 Android 底層效能優化與邊緣端 AI (On-Device AI) 部署的架構師。請根據以下抽象化架構設計，為我生成完整的 Kotlin 實作程式碼、目錄結構與核心類別。
 
---
 
## 一、 系統架構設計（策略模式與抽象化）
 
為了支援未來多種不同格式的模型（ONNX、GGUF、CoreML/TFLite）進行橫向對比，系統必須將「文字處理」、「模型推理」與「音訊播放」徹底解耦。
 
### 1. 核心抽象介面 (Core Abstraction)
 
```kotlin
// 1. 音素轉換器介面：負責將各國文字轉為模型看得懂的音標符號 (Phonemes)
interface Phonemizer {
    fun textToPhonemes(text: String, locale: String): List<String>
}
 
// 2. 模型推理引擎介面：負責載入模型、接收音素並噴出 PCM 語音數據
interface AudioInferenceEngine {
    fun initialize(modelPath: String, configPath: String)
    fun generateAudio(phonemes: List<String>, voiceStyleId: String, speed: Float): FloatArray
    fun release()
}
 
// 3. 串流播放器介面：負責接收 PCM 數據並在本地低延遲播放，具備記憶體自動釋放機制
interface AudioPlayer {
    fun play(pcmData: FloatArray, sampleRate: Int)
    fun stop()
    fun isPlaying(): Boolean
}
 
```
## 二、 首期實作目標：Kokoro-82M ONNX 引擎
請依據上述介面，實作第一組具體的本地離線驅動模組：
### 1. KokoroPhonemizer 實作
* **邏輯：** 整合輕量化 C++ 庫（或純 Kotlin 實現）的音標轉換。將輸入的中文字字串轉換為 Kokoro 模型專用的國際音標/音素數值（如 "你好" -> n i h a o）。
### 2. KokoroOnnxEngine 實作（使用 onnxruntime-android）
* **記憶體管理與安全防護：**
   * 模型體積約 300MB-500MB。必須在背景執行緒（Dispatchers.Default）異步載入，嚴禁阻塞 UI 主執行緒。
   * 實作「文本切句器（Text Splitter）」，以標點符號為單位，每次限制推理字數（如小於 50 字），避免大量文字推算導致手機 OOM（Out Of Memory）崩潰。
* **輸入/輸出對應：**
   * 輸入：List<String>（音素）、傳入對應的幾 KB 聲音特徵向量（如 bella 或 sarah 權重陣列）、語速參數 speed（浮點數）。
   * 輸出：模型推算出的 FloatArray（PCM 原始音訊數據）。
### 3. PcmAudioPlayer 實作（使用 Android AudioTrack）
* **邏輯：** 建立 AudioTrack 實例（設定為 AudioFormat.ENCODING_PCM_FLOAT，採樣率通常為 24000Hz 或 16000Hz，視 Kokoro 規格而定），直接將 FloatArray 寫入緩衝區進行極低延遲播放。
## 三、 請為我生成以下內容
1. **專案目錄結構（Project Structure）：** 採用 Clean Architecture（Data, Domain, Presentation 層分離）。
2. **核心依賴設定：** 提供 build.gradle.kts 中需要引入的 ONNX Runtime 與相關 KTX 庫。
3. **核心程式碼：**
   * 上述 3 個抽象 Interface。
   * KokoroOnnxEngine.kt 的完整實作（包含 ONNX 記憶體初始化與安全釋放 session.close()）。
   * 一個簡單的 Jetpack Compose UI 範例，包含：文字輸入框、音色下拉選單（Voice Selector）、語速拉桿（Slider）、以及「生成並播放」按鈕。
**安全與隱私限制宣告：** 本專案為 100% 離線運行，程式碼中**嚴禁**出現任何網路請求（Http/Websocket）、第三方雲端 API 呼叫、或任何分析追蹤（Analytics）SDK。


然後這 app 我要叫 chat，就在這個專案底下建，我已經有建好 chat 資料夾了這裡就是 root，app id 要叫 cc.cppdesigns.chat，他裡面要有可以選模型匯入的操作（複製到 app 資料夾並刪除或是直接指到那個路徑），然後匯入文字後，要開始 TTS 時字幕都要顯示出來跟著動，如果使用者切到該地方，就要中斷語音然後接著播那一開始的地方，類似 Spotify 有歌詞顯示的那個功能