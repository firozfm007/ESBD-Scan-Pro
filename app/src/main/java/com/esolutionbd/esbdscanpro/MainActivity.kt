package com.esolutionbd.esbdscanpro

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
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
            val pdfUri = scan?.pdf?.uri
            if (pdfUri != null) {
                try {
                    val docs = documentsDir()
                    val name = "ESBD_Scan_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.pdf"
                    val output = File(docs, name)
                    contentResolver.openInputStream(pdfUri)?.use { input ->
                        FileOutputStream(output).use { out -> input.copyTo(out) }
                    }
                    scanMessage = "স্ক্যান সফলভাবে সংরক্ষণ হয়েছে: $name"
                    refreshDocuments++
                } catch (e: Exception) {
                    scanMessage = "ফাইল সংরক্ষণ করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
                }
            } else {
                scanMessage = "স্ক্যান সম্পন্ন হয়েছে, কিন্তু PDF পাওয়া যায়নি।"
            }
        } else {
            scanMessage = "স্ক্যান বাতিল করা হয়েছে।"
        }
    }

    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val source = pendingBackup
        if (uri != null && source != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { output ->
                    FileInputStream(source).use { input -> input.copyTo(output) }
                }
                scanMessage = "Backup ফাইল নির্বাচিত স্থানে সংরক্ষণ হয়েছে। Google Drive নির্বাচন করলে Drive-এ থাকবে।"
            } catch (e: Exception) {
                scanMessage = "Backup ব্যর্থ: ${e.localizedMessage ?: "Unknown error"}"
            }
        }
        pendingBackup = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Page)) {
                ScannerHome(
                    message = scanMessage,
                    documents = remember(refreshDocuments) {
                        documentsDir().listFiles()
                            ?.filter { it.extension.equals("pdf", true) }
                            ?.sortedByDescending { it.lastModified() } ?: emptyList()
                    },
                    onScan = ::startScan,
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

    private fun backupFile(file: File) {
        pendingBackup = file
        backupLauncher.launch(file.name)
    }

    private fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share PDF"))
        } catch (e: Exception) {
            scanMessage = "শেয়ার করা যায়নি: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    private fun openFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Open PDF"))
        } catch (e: Exception) {
            scanMessage = "PDF খোলার অ্যাপ পাওয়া যায়নি অথবা ফাইল খোলা যায়নি।"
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
                Text(if (bangla) "ডকুমেন্ট স্ক্যান করুন, PDF হিসেবে সংরক্ষণ করুন।" else "Scan documents and save them as PDF.", color = Color(0xFFD8E5F8), fontSize = 13.sp)
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onScan,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Navy)
                ) {
                    Icon(Icons.Default.DocumentScanner, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Text(if (bangla) "নতুন ডকুমেন্ট স্ক্যান" else "Scan New Document", fontWeight = FontWeight.Bold)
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (bangla) "আমার ডকুমেন্ট" else "My Documents", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Navy)
                    Text(if (bangla) "এই ডিভাইসে সংরক্ষিত স্ক্যান" else "Scans saved on this device", fontSize = 12.sp, color = Color.Gray)
                }
                Text("${documents.size} PDF", color = Blue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
            if (documents.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFF9AAAC2), modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(if (bangla) "এখনো কোনো স্ক্যান নেই" else "No scans yet", color = Navy, fontWeight = FontWeight.SemiBold)
                    Text(if (bangla) "উপরের বাটনে চাপ দিয়ে প্রথম ডকুমেন্ট স্ক্যান করুন।" else "Tap the button above to scan your first document.", color = Color.Gray, fontSize = 12.sp)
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
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = Color(0xFFFFEEEE), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFD64545)) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).clickable { onOpen(file) }) {
                Text(file.name, color = Navy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                Text("${file.length() / 1024} KB · ${SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(file.lastModified()))}", color = Color.Gray, fontSize = 10.sp)
            }
            IconButton(onClick = { onBackup(file) }) { Icon(Icons.Default.CloudUpload, contentDescription = "Backup", tint = Blue) }
            IconButton(onClick = { onShare(file) }) { Icon(Icons.Default.Share, contentDescription = "Share", tint = Blue) }
            IconButton(onClick = { onDelete(file) }) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Gray) }
        }
    }
}
