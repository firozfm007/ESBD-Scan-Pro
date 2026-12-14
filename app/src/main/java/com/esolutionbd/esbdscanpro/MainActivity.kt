package com.esolutionbd.esbdscanpro

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF102B55)
private val Blue = Color(0xFF2563EB)
private val Page = Color(0xFFF3F6FB)

class MainActivity : ComponentActivity() {
    private var scanMessage by mutableStateOf("")
    private var refreshDocuments by mutableIntStateOf(0)
    private var pendingBackup by mutableStateOf<File?>(null)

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
                var saved = 0

                scan?.pdf?.uri?.let { pdfUri ->
                    val pdfFile = File(docs, "ESBD_Scan_$stamp.pdf")
                    copyUriToFile(pdfUri, pdfFile)
                    saved++
                }

                scan?.pages?.forEachIndexed { index, page ->
                    val jpgFile = File(docs, "ESBD_Scan_${stamp}_Page_${index + 1}.jpg")
                    copyUriToFile(page.imageUri, jpgFile)
                    saved++
                }

                scanMessage = if (saved > 0) {
                    "স্ক্যান সফল! PDF এবং JPG ফাইল সংরক্ষণ করা হয়েছে।"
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

    private val importPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) importPdf(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Page)) {
                ScannerHome(
                    message = scanMessage,
                    documents = remember(refreshDocuments) {
                        documentsDir().listFiles()
                            ?.filter { it.isFile && (it.extension.equals("pdf", true) || it.extension.equals("jpg", true) || it.extension.equals("jpeg", true)) }
                            ?.sortedByDescending { it.lastModified() } ?: emptyList()
                    },
                    onScan = ::startScan,
                    onImportPdf = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                    onBackup = ::backupFile,
                    onShare = ::shareFile,
                    onDelete = ::deleteFile,
                    onOpen = ::openFile,
                    onClearMessage = { scanMessage = "" }
                )
            }
        }
    }

    private fun documentsDir(): File = File(filesDir, "Scans").apply { mkdirs() }

    private fun copyUriToFile(uri: Uri, destination: File) {
        contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destination).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("ফাইল পড়া যায়নি")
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
            refreshDocuments++
            scanMessage = "PDF অ্যাপে যুক্ত হয়েছে: $safeName"
        } catch (e: Exception) {
            scanMessage = "PDF যুক্ত করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    private fun backupFile(file: File) {
        pendingBackup = file
        backupLauncher.launch(file.name)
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
            refreshDocuments++
            scanMessage = "ফাইল মুছে ফেলা হয়েছে।"
        }
    }
}

@Composable
private fun ScannerHome(
    message: String,
    documents: List<File>,
    onScan: () -> Unit,
    onImportPdf: () -> Unit,
    onBackup: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
    onOpen: (File) -> Unit,
    onClearMessage: () -> Unit
) {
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
                    Text(if (bangla) "PDF ও JPG ফাইল" else "PDF and JPG files", fontSize = 12.sp, color = Color.Gray)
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
