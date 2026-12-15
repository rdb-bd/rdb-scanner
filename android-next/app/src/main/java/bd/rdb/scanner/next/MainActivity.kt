package bd.rdb.scanner.next

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

private val Teal = Color(0xFF0E7C6B)
private val Ink = Color(0xFF1B1F1E)
private val Muted = Color(0xFF6B7280)
private val Paper = Color(0xFFF6F6F4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Teal, background = Paper, surface = Color.White,
                    onBackground = Ink, onSurface = Ink
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Paper) { ScannerApp() }
            }
        }
    }
}

private enum class Screen { Home, Camera, Editor, Document }

private fun docsDir(context: Context): File =
    File(context.filesDir, "docs").apply { mkdirs() }

private fun listDocs(context: Context): List<File> =
    docsDir(context).listFiles()?.filter { it.isDirectory }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()

private fun pageFiles(doc: File): List<File> =
    doc.listFiles()?.filter { it.name.startsWith("page-") && it.name.endsWith(".jpg") }
        ?.sortedBy { it.name } ?: emptyList()

private fun savePage(doc: File, bitmap: Bitmap) {
    val index = pageFiles(doc).size + 1
    val file = File(doc, "page-%03d.jpg".format(index))
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
}

private fun newDoc(context: Context): File {
    val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
    return File(docsDir(context), "Scan $stamp").apply { mkdirs() }
}

private fun loadBitmap(file: File): Bitmap? {
    val opts = BitmapFactory.Options()
    opts.inSampleSize = 1
    val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
    val maxDim = 2400
    val m = maxOf(bmp.width, bmp.height)
    if (m <= maxDim) return bmp
    val s = maxDim.toFloat() / m
    return Bitmap.createScaledBitmap(
        bmp, (bmp.width * s).toInt(), (bmp.height * s).toInt(), true
    )
}

@Composable
private fun ScannerApp() {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(Screen.Home) }
    var currentDoc by remember { mutableStateOf<File?>(null) }
    var working by remember { mutableStateOf<Bitmap?>(null) }
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var refresh by remember { mutableStateOf(0) }

    fun acceptCapture(bitmap: Bitmap) {
        val cropped = ScanEngine.autoCrop(bitmap)
        val enhanced = ScanEngine.applyFilter(cropped, "Magic Pro")
        original = cropped
        working = enhanced
        if (currentDoc == null) currentDoc = newDoc(context)
        screen = Screen.Editor
    }

    when (screen) {
        Screen.Home -> HomeScreen(
            refresh = refresh,
            onScan = { currentDoc = null; screen = Screen.Camera },
            onImport = { bitmap -> currentDoc = null; acceptCapture(bitmap) },
            onOpen = { doc -> currentDoc = doc; screen = Screen.Document }
        )
        Screen.Camera -> CameraScreen(
            onBack = { screen = Screen.Home },
            onCapture = { bitmap -> acceptCapture(bitmap) },
            onImport = { bitmap -> acceptCapture(bitmap) }
        )
        Screen.Editor -> EditorScreen(
            bitmap = working,
            original = original,
            onBack = { screen = Screen.Camera },
            onChange = { working = it },
            onDone = {
                val doc = currentDoc ?: newDoc(context).also { currentDoc = it }
                working?.let { savePage(doc, it) }
                refresh++
                screen = Screen.Document
            }
        )
        Screen.Document -> DocumentScreen(
            doc = currentDoc,
            onBack = { screen = Screen.Home },
            onAdd = { screen = Screen.Camera }
        )
    }
}

@Composable
private fun HomeScreen(
    refresh: Int,
    onScan: () -> Unit,
    onImport: (Bitmap) -> Unit,
    onOpen: (File) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val docs = remember(refresh) { listDocs(context) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)?.let { onImport(it) }
            }
        }
    }
    val tools = listOf(
        "Smart Scan", "PDF Tools", "Import Images", "Import Files",
        "ID Cards", "Extract Text", "Donation", "All"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("RDB Scanner", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Free document scanner, no ads", color = Muted)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Search documents") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            for (row in tools.chunked(4)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    for (tool in row) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f).clickable {
                                when (tool) {
                                    "Smart Scan", "ID Cards" -> onScan()
                                    "Import Images", "Import Files" -> picker.launch("image/*")
                                    "Donation" -> context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://rdb-bd.github.io/donate/")
                                        )
                                    )
                                    else -> Toast.makeText(
                                        context, tool, Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }.padding(vertical = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(56.dp).clip(CircleShape)
                                    .background(Color(0xFFE3F4F1)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tool.take(1), color = Teal, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(tool, fontSize = 12.sp, color = Ink)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Recents", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(8.dp))
            if (docs.isEmpty()) {
                Text("No documents yet. Tap Smart Scan.", color = Muted)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(docs.filter { it.name.contains(query, ignoreCase = true) }) { doc ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(doc) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val thumb = remember(doc.absolutePath) {
                                pageFiles(doc).firstOrNull()?.let { loadBitmap(it) }
                            }
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = doc.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.size(12.dp))
                            }
                            Column {
                                Text(doc.name, fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "${pageFiles(doc).size} pages",
                                    color = Muted, fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        }
        Button(
            onClick = onScan,
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 28.dp).size(72.dp)
        ) { Text("Scan", color = Color.White, fontSize = 13.sp) }
    }
}

@Composable
private fun CameraScreen(
    onBack: () -> Unit,
    onCapture: (Bitmap) -> Unit,
    onImport: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }
    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)?.let { onImport(it) }
            }
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var mode by remember { mutableStateOf("Single") }

    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("Smart Scan", fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            Text("Import", color = Teal, modifier = Modifier.clickable {
                picker.launch("image/*")
            })
        }
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(460.dp)
                .clip(RoundedCornerShape(18.dp)).background(Color(0xFFE8EDEB)),
            contentAlignment = Alignment.Center
        ) {
            if (hasPermission) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val providerFuture = ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener({
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.setSurfaceProvider(previewView.surfaceProvider)
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                .build()
                            imageCapture = capture
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                ctx as ComponentActivity,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview, capture
                            )
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("Camera permission needed", color = Muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("Word", "Sign", "Single", "Batch", "ID Card").forEach { name ->
                Text(
                    name,
                    color = if (name == mode) Teal else Muted,
                    fontWeight = if (name == mode) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clickable { mode = name }
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                val capture = imageCapture ?: return@Button
                val file = File(context.cacheDir, "capture.jpg")
                val options = ImageCapture.OutputFileOptions.Builder(file).build()
                capture.takePicture(
                    options, Executors.newSingleThreadExecutor(),
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(
                            output: ImageCapture.OutputFileResults
                        ) {
                            val bmp = loadBitmap(file)
                            if (bmp != null) {
                                (context as ComponentActivity).runOnUiThread {
                                    onCapture(bmp)
                                }
                            }
                        }

                        override fun onError(exception: ImageCaptureException) {
                            (context as ComponentActivity).runOnUiThread {
                                Toast.makeText(
                                    context, "Capture failed", Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                )
            },
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            shape = CircleShape,
            modifier = Modifier.size(76.dp)
        ) { Text("Go", color = Color.White) }
    }
}

@Composable
private fun EditorScreen(
    bitmap: Bitmap?,
    original: Bitmap?,
    onBack: () -> Unit,
    onChange: (Bitmap) -> Unit,
    onDone: () -> Unit
) {
    var filter by remember { mutableStateOf("Magic Pro") }
    var showOriginal by remember { mutableStateOf(false) }
    val shown = if (showOriginal) original else bitmap
    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text(
                if (showOriginal) "Original" else "Compare", color = Muted,
                modifier = Modifier.clickable { showOriginal = !showOriginal }
            )
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(400.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xFFF1F5F4)),
            contentAlignment = Alignment.Center
        ) {
            if (shown != null) {
                Image(
                    bitmap = shown.asImageBitmap(),
                    contentDescription = "Scanned page",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("No page", color = Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Retake", color = Ink, modifier = Modifier.clickable { onBack() })
            Text("Left", color = Ink, modifier = Modifier.clickable {
                bitmap?.let { onChange(ScanEngine.rotate(it, -90f)) }
            })
            Text("Crop", color = Ink, modifier = Modifier.clickable {
                bitmap?.let { onChange(ScanEngine.autoCrop(it)) }
            })
            Button(
                onClick = onDone,
                colors = ButtonDefaults.buttonColors(containerColor = Teal)
            ) { Text("Done", color = Color.White) }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (name in ScanEngine.filterNames) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (name == filter) Color(0xFFE3F4F1) else Paper
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.clickable {
                        filter = name
                        val base = original ?: bitmap
                        if (base != null) onChange(ScanEngine.applyFilter(base, name))
                    }
                ) {
                    Text(
                        name, modifier = Modifier.padding(12.dp),
                        color = if (name == filter) Teal else Ink, fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentScreen(doc: File?, onBack: () -> Unit, onAdd: () -> Unit) {
    val context = LocalContext.current
    var pageIndex by remember { mutableStateOf(0) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    if (doc == null) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Text("No document", color = Muted)
        }
        return
    }
    val pages = pageFiles(doc)
    val current = pages.getOrNull(pageIndex)
    val bitmap = remember(current?.absolutePath) { current?.let { loadBitmap(it) } }

    fun sharePdf() {
        val bitmaps = pages.mapNotNull { loadBitmap(it) }
        val pdf = File(context.cacheDir, doc.name + ".pdf")
        if (ScanEngine.savePdf(bitmaps, pdf)) {
            val uri = FileProvider.getUriForFile(
                context, "bd.rdb.scanner.next.fileprovider", pdf
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share PDF"))
        }
    }

    fun runOcr() {
        val bmp = bitmap ?: return
        val recognizer = TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS
        )
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { result -> ocrText = result.text }
            .addOnFailureListener { ocrText = "OCR failed" }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("Tags +", color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        Text(doc.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        Text(
            "Page ${if (pages.isEmpty()) 0 else pageIndex + 1} / ${pages.size}",
            color = Muted, fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(420.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xFFF1F5F4)),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = doc.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("No pages", color = Muted)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pages.forEachIndexed { index, file ->
                val thumb = remember(file.absolutePath) { loadBitmap(file) }
                if (thumb != null) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "Page ${index + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                            .clickable { pageIndex = index }
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Add", color = Ink, modifier = Modifier.clickable { onAdd() })
            Text("Share", color = Ink, modifier = Modifier.clickable { sharePdf() })
            Text("To Word", color = Ink, modifier = Modifier.clickable { runOcr() })
            Text("Delete", color = Color(0xFFB3261E), modifier = Modifier.clickable {
                current?.delete()
                pageIndex = 0
            })
        }
    }

    if (ocrText != null) {
        AlertDialog(
            onDismissRequest = { ocrText = null },
            title = { Text("Extracted Text") },
            text = {
                Text(
                    if (ocrText.isNullOrBlank()) "No text found" else ocrText!!,
                    modifier = Modifier.height(300.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, ocrText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share text"))
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = { ocrText = null }) { Text("Close") }
            }
        )
    }
}
