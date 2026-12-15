package com.esolutionbd.esbdscanpro

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.whenResumed
import kotlinx.coroutines.launch
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private val Navy = Color(0xFF102B55)
private val Blue = Color(0xFF2563EB)
private val Page = Color(0xFFF3F6FB)

class MainActivity : ComponentActivity() {
    private var scanMessage by mutableStateOf("")
    private var refreshDocuments by mutableIntStateOf(0)
    private var pendingBackup by mutableStateOf<File?>(null)
    private var pendingExport by mutableStateOf<File?>(null)
    private var exportMode by mutableStateOf("")
    private var previewFile by mutableStateOf<File?>(null)
    private var aiLabels by mutableStateOf<List<Pair<String, Float>>>(emptyList())
    private var aiBusy by mutableStateOf(false)
    private var aiError by mutableStateOf("")
    private var extractedText by mutableStateOf("")
    private var textBusy by mutableStateOf(false)
    private var tts: TextToSpeech? = null
    private var firebaseReady = false
    private var cameraPermissionGranted by mutableStateOf(false)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPermissionGranted = granted
        scanMessage = if (granted) "ক্যামেরা ব্যবহারের অনুমতি দেওয়া হয়েছে।" else "ক্যামেরা ব্যবহার করতে Camera permission প্রয়োজন। Settings থেকে অনুমতি দিন।"
    }

    private val scanner by lazy {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(24)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF,
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options)
    }

    private val scanLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            try {
                val docs = documentsDir()
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                var saved = false
                scan?.pdf?.uri?.let { pdfUri ->
                    val pdfFile = File(docs, "ESBD_Scan_$stamp.pdf")
                    copyUriToFile(pdfUri, pdfFile)
                    val pageDir = File(docs, ".ESBD_Scan_$stamp").apply { mkdirs() }
                    scan.pages?.forEachIndexed { index, page ->
                        val jpgFile = File(pageDir, "Page_${index + 1}.jpg")
                        saveScanPage(page.imageUri, jpgFile)
                    }
                    saved = true
                }

                scanMessage = if (saved) {
                    "স্ক্যান সফল! একটি ডকুমেন্ট সংরক্ষণ করা হয়েছে। PDF/JPG বেছে সেভ বা শেয়ার করুন।"
                } else {
                    "স্ক্যান সম্পন্ন হয়েছে, কিন্তু কোনো ফাইল পাওয়া যায়নি।"
                }
                refreshDocuments++
            } catch (e: Exception) {
                scanMessage = "ফাইল সংরক্ষণ করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
            }
        } else {
            scanMessage = "স্ক্যান বাতিল করা হয়েছে।"
        }
    }

    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val source = pendingBackup
        if (uri != null && source != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(source).use { input -> input.copyTo(output) }
                }
                scanMessage = "ফাইল নির্বাচিত স্থানে Backup হয়েছে।"
            } catch (e: Exception) {
                scanMessage = "Backup ব্যর্থ: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
        pendingBackup = null
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) analyzeImage(uri)
    }

    private var pendingCameraFile: File? = null
    private val cameraCapture = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val imageFile = pendingCameraFile
        pendingCameraFile = null
        if (success && imageFile != null && imageFile.exists() && imageFile.length() > 0L) {
            analyzeImage(Uri.fromFile(imageFile))
        } else {
            aiError = "ক্যামেরায় ছবি তোলা যায়নি। আবার চেষ্টা করুন।"
        }
    }

    private val importPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importPdf(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraPermissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Page)) {
                ScannerHome(
                    message = scanMessage,
                    documents = remember(refreshDocuments) {
                        documentsDir().listFiles()
                            ?.filter { it.isFile && it.extension.equals("pdf", true) }
                            ?.sortedByDescending { it.lastModified() } ?: emptyList()
                    },
                    onScan = ::startScan,
                    onAiCamera = ::launchCamera,
                    onAiGallery = { imagePicker.launch("image/*") },
                    onSpeak = ::speakText,
                    aiLabels = aiLabels,
                    aiBusy = aiBusy,
                    aiError = aiError,
                    onDismissAi = { aiLabels = emptyList(); aiError = "" },
                    extractedText = extractedText,
                    textBusy = textBusy,
                    onReadPdfText = ::readPdfText,
                    onDismissText = { extractedText = "" },
                    onImportPdf = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                    onBackup = ::chooseBackup,
                    onShare = ::chooseShare,
                    onDelete = ::deleteFile,
                    onOpen = { previewFile = it },
                    previewFile = previewFile,
                    onClosePreview = { previewFile = null },
                    onClearMessage = { scanMessage = "" },
                    exportRequest = pendingExport,
                    exportMode = exportMode,
                    onExportChoice = { format ->
                        pendingExport?.let { exportDocument(it, format, exportMode) }
                        pendingExport = null
                        exportMode = ""
                    },
                    onDismissExport = { pendingExport = null; exportMode = "" }
                )
            }
        }
        lifecycleScope.launch {
            lifecycle.whenResumed {
                if (!cameraPermissionGranted) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
        }
    }

    private fun ensureFirebaseReady(): Boolean {
        if (firebaseReady) return true
        return try {
            FirebaseApp.initializeApp(this)
            val appCheckFactory: AppCheckProviderFactory = if (BuildConfig.DEBUG) {
                val factoryClass = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                factoryClass.getMethod("getInstance").invoke(null) as AppCheckProviderFactory
            } else PlayIntegrityAppCheckProviderFactory.getInstance()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(appCheckFactory)
            firebaseReady = true
            true
        } catch (e: Exception) {
            aiError = "Firebase প্রস্তুত করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}"
            false
        }
    }

    private fun launchCamera() {
        if (!cameraPermissionGranted) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            aiError = "ক্যামেরা ব্যবহারের অনুমতি দিন, তারপর আবার চেষ্টা করুন।"
            return
        }
        try {
            val file = File(cacheDir, "camera_ai_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = file
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            cameraCapture.launch(uri)
        } catch (e: Exception) {
            pendingCameraFile = null
            aiError = "ক্যামেরা চালু করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}"
        }
    }

    private fun speakText(value: String) {
        if (value.isBlank()) return
        if (tts == null) {
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale("bn", "BD")
                    tts?.speak(value, TextToSpeech.QUEUE_FLUSH, null, "esbd_speech")
                }
            }
        } else tts?.speak(value, TextToSpeech.QUEUE_FLUSH, null, "esbd_speech")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private fun analyzeImage(uri: Uri) {
        aiBusy = true
        aiError = "ছবি বিশ্লেষণ শুরু হচ্ছে..."
        aiLabels = emptyList()

        // Keep the fast on-device labels as a local fallback.
        try {
            val image = InputImage.fromFilePath(this, uri)
            val labeler = ImageLabeling.getClient(
                ImageLabelerOptions.Builder().setConfidenceThreshold(0.35f).build()
            )
            labeler.process(image)
                .addOnSuccessListener { labels ->
                    aiLabels = labels.sortedByDescending { it.confidence }
                        .take(8).map { it.text to it.confidence }
                    labeler.close()
                }
                .addOnFailureListener { labeler.close() }
        } catch (_: Exception) { }

        // Cloud image understanding: detailed object/plant identification and multilingual explanation.
        lifecycleScope.launch {
            try {
                if (!ensureFirebaseReady()) throw IllegalStateException(aiError)
                val bitmap = contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input)
                } ?: throw IllegalStateException("ছবিটি খোলা যায়নি")
                val scaled = if (bitmap.width > 1400 || bitmap.height > 1400) {
                    val ratio = minOf(1400f / bitmap.width, 1400f / bitmap.height)
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * ratio).toInt().coerceAtLeast(1),
                        (bitmap.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else bitmap
                val output = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, output)
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()

                val model = Firebase.ai(
                    backend = GenerativeBackend.googleAI()
                ).generativeModel("gemini-2.5-flash")

                val prompt = content {
                    text(
                        "Analyze this image carefully. Identify the main object. If it is a plant, " +
                        "try to identify the exact plant/species and distinguish similar varieties; " +
                        "state uncertainty instead of guessing. If it is a document or book, " +
                        "transcribe all clearly visible text and summarize it. Otherwise describe " +
                        "the object, visible details and likely use. Reply in Bengali first, then " +
                        "English. Keep the answer useful and factual."
                    )
                    inlineData(output.toByteArray(), "image/jpeg")
                }
                val response = model.generateContent(prompt)
                val answer = response.text?.trim().orEmpty()
                aiError = if (answer.isNotBlank()) "Gemini AI বিশ্লেষণ:\n\n$answer"
                    else "Gemini AI কোনো উত্তর দেয়নি।"
                if (answer.isNotBlank()) speakText(answer)
            } catch (e: Exception) {
                aiError = "Gemini AI সংযোগ ব্যর্থ: ${e.localizedMessage ?: "ইন্টারনেট বা App Check পরীক্ষা করুন"}"
            } finally {
                aiBusy = false
            }
        }
    }

    private fun readPdfText(file: File) {
        if (textBusy) return
        textBusy = true
        extractedText = ""
        lifecycleScope.launch(Dispatchers.IO) {
            val output = StringBuilder()
            var recognizer: com.google.mlkit.vision.text.TextRecognizer? = null
            try {
                if (!ensureFirebaseReady()) throw IllegalStateException(aiError)
                recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val model = Firebase.ai(backend = GenerativeBackend.googleAI())
                    .generativeModel("gemini-2.5-flash")
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        val totalPages = renderer.pageCount
                        for (index in 0 until totalPages) {
                            val pageBitmap = renderer.openPage(index).use { page ->
                                val width = 1400
                                val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bmp ->
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                }
                            }
                            var latinText = ""
                            try {
                                val latch = java.util.concurrent.CountDownLatch(1)
                                recognizer.process(InputImage.fromBitmap(pageBitmap, 0))
                                    .addOnSuccessListener { latinText = it.text }
                                    .addOnCompleteListener { latch.countDown() }
                                if (!latch.await(45, java.util.concurrent.TimeUnit.SECONDS)) latinText = ""
                            } catch (_: Exception) { }

                            var pageText = ""
                            try {
                                val bytes = java.io.ByteArrayOutputStream().use { stream ->
                                    pageBitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
                                    stream.toByteArray()
                                }
                                val prompt = content {
                                    text(
                                        "Extract all readable text from this document page exactly. " +
                                        "Preserve Bengali and English, numbers, punctuation, headings, " +
                                        "line order and paragraph breaks. Do not summarize, translate, " +
                                        "explain or invent missing text. Return only extracted text. " +
                                        "If no text is readable, return [No readable text]."
                                    )
                                    inlineData(bytes, "image/jpeg")
                                }
                                pageText = model.generateContent(prompt).text?.trim().orEmpty()
                            } catch (_: Exception) {
                                pageText = latinText
                            }
                            if (pageText.isBlank() || pageText == "[No readable text]") pageText = latinText
                            output.append("\n--- পৃষ্ঠা ${index + 1}/$totalPages ---\n")
                                .append(pageText.ifBlank { "[কোনো লেখা শনাক্ত হয়নি]" })
                                .append("\n")
                            pageBitmap.recycle()
                            withContext(Dispatchers.Main) { extractedText = output.toString() }
                        }
                    }
                }
            } catch (e: Exception) {
                output.append("\nপড়তে সমস্যা হয়েছে: ").append(e.localizedMessage ?: "অজানা ত্রুটি")
            } finally {
                recognizer?.close()
            }
            withContext(Dispatchers.Main) {
                extractedText = if (output.isBlank()) "কোনো লেখা শনাক্ত হয়নি।" else output.toString()
                textBusy = false
            }
        }
    }

    private fun documentsDir(): File = File(filesDir, "Scans").apply { mkdirs() }

    private fun copyUriToFile(uri: Uri, destination: File) {
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destination).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("ফাইল পড়া যায়নি")
    }

    // Preserve the scanner's full pixel dimensions and JPEG quality while normalizing EXIF rotation.
    private fun saveScanPage(uri: Uri, destination: File) {
        val raw = File(cacheDir, "scan_raw_${System.currentTimeMillis()}.jpg")
        copyUriToFile(uri, raw)
        val bitmap = BitmapFactory.decodeFile(raw.absolutePath)
            ?: throw IllegalStateException("স্ক্যানের ছবি পড়া যায়নি")
        val exif = ExifInterface(raw.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val corrected = if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } else bitmap
        FileOutputStream(destination).use { output ->
            if (!corrected.compress(Bitmap.CompressFormat.JPEG, 100, output)) {
                throw IllegalStateException("উচ্চমানের JPG তৈরি করা যায়নি")
            }
        }
        if (corrected !== bitmap) corrected.recycle()
        bitmap.recycle()
        raw.delete()
    }

    private fun startScan() {
        scanMessage = "স্ক্যানার চালু হচ্ছে..."
        scanner.getStartScanIntent(this)
            .addOnSuccessListener { sender ->
                scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            .addOnFailureListener { error ->
                scanMessage = "স্ক্যানার চালু করা যায়নি। Google Play services আপডেট করুন। ${error.localizedMessage ?: ""}"
            }
    }

    private fun importPdf(uri: Uri) {
        try {
            val displayName = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "Imported_${System.currentTimeMillis()}.pdf"
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .let { if (it.lowercase(Locale.US).endsWith(".pdf")) it else "$it.pdf" }
            val destination = File(documentsDir(), "${System.currentTimeMillis()}_$safeName")
            copyUriToFile(uri, destination)
            try {
                ParcelFileDescriptor.open(destination, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        if (renderer.pageCount < 1) throw IllegalArgumentException("PDF-এ কোনো পৃষ্ঠা নেই")
                    }
                }
            } catch (e: Exception) {
                destination.delete()
                throw IllegalArgumentException("ফাইলটি বৈধ বা খোলার উপযোগী PDF নয়: ${e.localizedMessage ?: "অজানা সমস্যা"}")
            }
            refreshDocuments++
            scanMessage = "PDF অ্যাপে যুক্ত হয়েছে: $safeName"
        } catch (e: Exception) {
            scanMessage = "PDF যুক্ত করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    private fun chooseBackup(file: File) {
        pendingExport = file
        exportMode = "save"
    }

    private fun chooseShare(file: File) {
        pendingExport = file
        exportMode = "share"
    }

    private fun exportDocument(pdf: File, format: String, mode: String) {
        val pageDir = File(documentsDir(), ".${pdf.nameWithoutExtension}")
        val jpgs = pageDir.listFiles()?.filter { it.isFile && it.extension.equals("jpg", true) }?.sortedBy { it.name } ?: emptyList()
        if (format == "pdf") {
            if (mode == "save") {
                pendingBackup = pdf
                backupLauncher.launch(pdf.name)
            } else shareFile(pdf)
            return
        }
        if (jpgs.isEmpty()) {
            scanMessage = "এই ডকুমেন্টের JPG পেজ পাওয়া যায়নি।"
            return
        }
        if (mode == "share") {
            try {
                val uris = jpgs.map { fileUri(it) }
                val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND) else Intent(Intent.ACTION_SEND_MULTIPLE)
                intent.type = "image/jpeg"
                if (uris.size == 1) intent.putExtra(Intent.EXTRA_STREAM, uris.first())
                else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(intent, "Share JPG pages"))
            } catch (e: Exception) {
                scanMessage = "JPG শেয়ার করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
            }
        } else {
            try {
                val zip = File(cacheDir, "${pdf.nameWithoutExtension}_JPG_Pages.zip")
                ZipOutputStream(FileOutputStream(zip)).use { out ->
                    jpgs.forEach { jpg ->
                        out.putNextEntry(ZipEntry(jpg.name))
                        FileInputStream(jpg).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
                pendingBackup = zip
                backupLauncher.launch(zip.name)
            } catch (e: Exception) {
                scanMessage = "JPG তৈরি করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
    }

    private fun fileUri(file: File) =
        FileProvider.getUriForFile(this, "$packageName.fileprovider", file)

    private fun mimeType(file: File): String =
        if (file.extension.equals("jpg", true) || file.extension.equals("jpeg", true)) "image/jpeg" else "application/pdf"

    private fun shareFile(file: File) {
        try {
            val uri = fileUri(file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType(file)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share file"))
        } catch (e: Exception) {
            scanMessage = "শেয়ার করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    private fun openFile(file: File) {
        try {
            val uri = fileUri(file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, if (mimeType(file) == "application/pdf") "Open PDF" else "Open image"))
        } catch (e: Exception) {
            scanMessage = "ফাইল খোলার উপযুক্ত অ্যাপ পাওয়া যায়নি।"
        }
    }

    private fun deleteFile(file: File) {
        if (file.delete()) {
            if (file.extension.equals("pdf", true)) {
                File(documentsDir(), ".${file.nameWithoutExtension}").deleteRecursively()
            }
            refreshDocuments++
            scanMessage = "ফাইল ও সংশ্লিষ্ট পৃষ্ঠা মুছে ফেলা হয়েছে।"
        } else {
            scanMessage = "ফাইল মুছে ফেলা যায়নি।"
        }
    }
}

@Composable
private fun ScannerHome(
    message: String,
    documents: List<File>,
    onScan: () -> Unit,
    onAiCamera: () -> Unit,
    onAiGallery: () -> Unit,
    onSpeak: (String) -> Unit,
    aiLabels: List<Pair<String, Float>>,
    aiBusy: Boolean,
    aiError: String,
    onDismissAi: () -> Unit,
    extractedText: String,
    textBusy: Boolean,
    onReadPdfText: (File) -> Unit,
    onDismissText: () -> Unit,
    onImportPdf: () -> Unit,
    onBackup: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
    onOpen: (File) -> Unit,
    previewFile: File?,
    onClosePreview: () -> Unit,
    onClearMessage: () -> Unit,
    exportRequest: File?,
    exportMode: String,
    onExportChoice: (String) -> Unit,
    onDismissExport: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (aiBusy || aiLabels.isNotEmpty() || aiError.isNotBlank()) {
        AlertDialog(
            onDismissRequest = onDismissAi,
            title = { Text("AI ছবি শনাক্তকরণ") },
            text = {
                Column {
                    if (aiBusy) { CircularProgressIndicator(); Text("ছবি বিশ্লেষণ হচ্ছে...", modifier = Modifier.padding(top = 8.dp)) }
                    if (aiError.isNotBlank()) {
                        SelectionContainer { Text(aiError) }
                        if (aiError.contains("বিশ্লেষণ")) TextButton(onClick = { onSpeak(aiError) }) { Text("শুনুন") }
                    }
                    aiLabels.forEach { (name, confidence) ->
                        Text("$name — ${(confidence * 100).toInt()}%", modifier = Modifier.padding(vertical = 3.dp))
                    }
                    if (aiLabels.isNotEmpty()) Text("এটি অন-ডিভাইস মডেলের অনুমান; সবসময় সঠিক নাও হতে পারে।", color = Color.Gray, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = onDismissAi) { Text("বন্ধ") } }
        )
    }
    if (extractedText.isNotBlank() || textBusy) {
        AlertDialog(
            onDismissRequest = onDismissText,
            title = { Text("ডকুমেন্ট থেকে পাওয়া লেখা") },
            text = {
                if (textBusy) CircularProgressIndicator()
                else {
                    val scrollState = androidx.compose.foundation.rememberScrollState()
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onSpeak(extractedText) }) { Text("লেখা শুনুন") }
                            TextButton(onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ESBD Scan Pro OCR", extractedText))
                            }) { Text("সব কপি করুন") }
                        }
                        SelectionContainer {
                            Text(extractedText, modifier = Modifier.heightIn(max = 420.dp).verticalScroll(scrollState))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismissText) { Text("বন্ধ") } }
        )
    }
    if (previewFile != null) {
        PdfPreviewDialog(file = previewFile, onDismiss = onClosePreview, onReadText = onReadPdfText)
    }
    if (exportRequest != null) {
        AlertDialog(
            onDismissRequest = onDismissExport,
            title = { Text(if (exportMode == "share") "কোন ফরম্যাট শেয়ার করবেন?" else "কোন ফরম্যাটে সেভ করবেন?") },
            text = { Text("PDF অথবা JPG নির্বাচন করুন। একাধিক পেজের JPG সেভ করলে ZIP ফাইলে সব পেজ থাকবে।") },
            confirmButton = { TextButton(onClick = { onExportChoice("pdf") }) { Text("PDF") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { onExportChoice("jpg") }) { Text("JPG") }
                    TextButton(onClick = onDismissExport) { Text("বাতিল") }
                }
            }
        )
    }
    var bangla by remember { mutableStateOf(true) }
    Surface(modifier = Modifier.fillMaxSize(), color = Page) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxWidth().background(Navy).padding(horizontal = 22.dp, vertical = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.size(54.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Blue, modifier = Modifier.size(34.dp))
                        }
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ESBD Scan Pro", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        Text("SMART DOCUMENT SCANNER", color = Color(0xFFBBD5FF), fontSize = 10.sp, letterSpacing = 1.2.sp)
                    }
                    IconButton(onClick = { bangla = !bangla }) {
                        Icon(Icons.Default.Language, contentDescription = "Language", tint = Color.White)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(if (bangla) "কাগজ থেকে ডিজিটাল—সহজেই" else "Paper to digital, made simple", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(if (bangla) "ডকুমেন্ট স্ক্যান করুন, PDF ও JPG হিসেবে সংরক্ষণ করুন।" else "Scan documents and save as PDF or JPG.", color = Color(0xFFD8E5F8), fontSize = 13.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onScan,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Navy)
                ) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(if (bangla) "নতুন ডকুমেন্ট স্ক্যান" else "Scan New Document", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(9.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onAiCamera, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                        Icon(Icons.Default.Image, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text(if (bangla) "ক্যামেরা" else "Camera")
                    }
                    OutlinedButton(onClick = onAiGallery, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text(if (bangla) "গ্যালারি" else "Gallery")
                    }
                }
                Spacer(Modifier.height(9.dp))
                OutlinedButton(
                    onClick = onImportPdf,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.width(9.dp))
                    Text(if (bangla) "ফোন থেকে PDF খুলুন" else "Open PDF from phone")
                }
            }
            if (message.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
                        .background(Color(0xFFE5EEFF), RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(message, modifier = Modifier.weight(1f), color = Navy, fontSize = 12.sp)
                    Text("×", modifier = Modifier.clickable { onClearMessage() }.padding(start = 8.dp), color = Navy, fontSize = 20.sp)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (bangla) "আমার ডকুমেন্ট" else "My Documents", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Navy)
                    Text(if (bangla) "প্রতিটি স্ক্যান একটি ডকুমেন্ট" else "One document per scan", fontSize = 12.sp, color = Color.Gray)
                }
                Text("${documents.size} Files", color = Blue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            if (documents.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFF9AAAC2), modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(if (bangla) "এখনো কোনো ডকুমেন্ট নেই" else "No documents yet", color = Navy, fontWeight = FontWeight.SemiBold)
                    Text(if (bangla) "স্ক্যান করুন অথবা ফোন থেকে PDF খুলুন।" else "Scan a document or open a PDF from your phone.", color = Color.Gray, fontSize = 12.sp)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(documents, key = { it.absolutePath }) { file ->
                        DocumentRow(file, onBackup, onShare, onDelete, onOpen)
                    }
                }
            }
            Text("© ESolutionBD By Firoz", modifier = Modifier.fillMaxWidth().padding(12.dp), color = Color.Gray, fontSize = 10.sp)
        }
    }
}

@Composable
private fun DocumentRow(
    file: File,
    onBackup: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
    onOpen: (File) -> Unit
) {
    val isJpg = file.extension.equals("jpg", true) || file.extension.equals("jpeg", true)
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = if (isJpg) Color(0xFFE8F3FF) else Color(0xFFFFEEEE), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(42.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (isJpg) Icons.Default.Image else Icons.Default.PictureAsPdf, contentDescription = null, tint = if (isJpg) Blue else Color(0xFFD64545))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable { onOpen(file) }) {
                Text(file.name, color = Navy, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1)
                Text("${if (isJpg) "JPG" else "PDF"} · ${file.length() / 1024} KB · ${SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))}", color = Color.Gray, fontSize = 9.sp)
            }
            IconButton(onClick = { onBackup(file) }) { Icon(Icons.Default.CloudUpload, contentDescription = "Backup", tint = Blue) }
            IconButton(onClick = { onShare(file) }) { Icon(Icons.Default.Share, contentDescription = "Share", tint = Blue) }
            IconButton(onClick = { onDelete(file) }) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Gray) }
        }
    }
}


@Composable
private fun PdfPreviewDialog(file: File, onDismiss: () -> Unit, onReadText: (File) -> Unit) {
    var pageCount by remember(file) { mutableIntStateOf(0) }
    var loading by remember(file) { mutableStateOf(true) }
    var error by remember(file) { mutableStateOf<String?>(null) }

    LaunchedEffect(file) {
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
                } to null
            } catch (e: Exception) {
                0 to (e.localizedMessage ?: "PDF খোলা যায়নি")
            }
        }
        pageCount = result.first
        error = result.second
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            color = Color(0xFFF3F6FB),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().background(Navy).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(file.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(if (pageCount > 0) "$pageCount পৃষ্ঠা" else "PDF Preview", color = Color(0xFFD8E5F8), fontSize = 12.sp)
                    }
                    TextButton(onClick = { onReadText(file) }) { Text("লেখা পড়ুন", color = Color.White) }
                    TextButton(onClick = onDismiss) { Text("বন্ধ", color = Color.White) }
                }
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Blue)
                            Spacer(Modifier.height(12.dp))
                            Text("PDF লোড হচ্ছে...", color = Navy)
                        }
                    }
                    error != null -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text("PDF দেখা যাচ্ছে না: $error", color = Color(0xFFB91C1C))
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(pageCount) { index ->
                            PdfPagePreview(file = file, pageIndex = index)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPagePreview(file: File, pageIndex: Int) {
    var bitmap by remember(file, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var error by remember(file, pageIndex) { mutableStateOf(false) }

    LaunchedEffect(file, pageIndex) {
        val rendered = withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        renderer.openPage(pageIndex).use { page ->
                            // Keep preview bitmaps small to avoid out-of-memory crashes on large/scanned PDFs.
                            val targetWidth = minOf(800, page.width.coerceAtLeast(1))
                            val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                            val targetHeight = (page.height * scale).toInt().coerceIn(1, 1200)
                            Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565).also { image ->
                                image.eraseColor(android.graphics.Color.WHITE)
                                page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                    }
                }
            } catch (_: Exception) { null }
        }
        if (rendered == null) error = true else bitmap = rendered
    }

    DisposableEffect(bitmap) {
        onDispose {
            bitmap?.recycle()
            bitmap = null
        }
    }

    Column {
        Text("পৃষ্ঠা ${pageIndex + 1}", color = Navy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            when {
                bitmap != null -> Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = "PDF page ${pageIndex + 1}",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
                error -> Text("এই পৃষ্ঠা দেখানো যাচ্ছে না।", modifier = Modifier.padding(16.dp), color = Color.Red)
                else -> Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Blue)
                }
            }
        }
    }
}
