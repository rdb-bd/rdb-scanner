package bd.rdb.scanner.next

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
                    primary = Teal,
                    background = Paper,
                    surface = Color.White,
                    onBackground = Ink,
                    onSurface = Ink
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Paper) {
                    ScannerApp()
                }
            }
        }
    }
}

private enum class Screen { Home, Camera, Editor, Document }

@Composable
private fun ScannerApp() {
    var screen by remember { mutableStateOf(Screen.Home) }
    when (screen) {
        Screen.Home -> HomeScreen(onScan = { screen = Screen.Camera })
        Screen.Camera -> CameraScreen(
            onBack = { screen = Screen.Home },
            onCapture = { screen = Screen.Editor }
        )
        Screen.Editor -> EditorScreen(
            onBack = { screen = Screen.Camera },
            onDone = { screen = Screen.Document }
        )
        Screen.Document -> DocumentScreen(onBack = { screen = Screen.Home })
    }
}

@Composable
private fun HomeScreen(onScan: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val tools = listOf(
        "Smart Scan", "PDF Tools", "Import Images", "Import Files",
        "ID Cards", "Extract Text", "Donation", "All"
    )
    val docs = listOf(
        "Scan 2026-12-15" to "3 pages",
        "Office Order" to "1 page",
        "ID Card" to "2 pages"
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("RDB Scanner", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Free document scanner, no ads", color = Muted)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search documents") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            for (row in tools.chunked(4)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    for (tool in row) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { if (tool == "Smart Scan") onScan() }
                                .padding(vertical = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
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
            Spacer(Modifier.height(12.dp))
            Text("Recents", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(docs.filter { it.first.contains(query, ignoreCase = true) }) { doc ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(doc.first, fontWeight = FontWeight.Bold, color = Ink)
                            Text(doc.second, color = Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Button(
            onClick = onScan,
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
                .size(72.dp)
        ) {
            Text("Scan", color = Color.White, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CameraScreen(onBack: () -> Unit, onCapture: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("Smart Scan", fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            Text("Flash", color = Muted)
        }
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFFE8EDEB)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Document guide", color = Muted)
                Text("Auto edge detection", color = Teal, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("Word", "Sign", "Single", "Batch", "ID Card").forEach { mode ->
                Text(
                    mode,
                    color = if (mode == "Single") Teal else Muted,
                    fontWeight = if (mode == "Single") FontWeight.Bold else FontWeight.Normal
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onCapture,
            colors = ButtonDefaults.buttonColors(containerColor = Teal),
            shape = CircleShape,
            modifier = Modifier.size(76.dp)
        ) {
            Text("Go", color = Color.White)
        }
    }
}

@Composable
private fun EditorScreen(onBack: () -> Unit, onDone: () -> Unit) {
    var filter by remember { mutableStateOf("Magic Pro") }
    val filters = listOf(
        "Original", "Lighten", "Magic Color", "Magic Pro", "No Shadow",
        "Enhance", "Grayscale", "B&W", "Sharpen"
    )
    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("Compare", color = Muted)
        }
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF1F5F4)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Scanned page", color = Ink, fontWeight = FontWeight.Bold)
                Text(filter, color = Teal)
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("Retake", "Left", "Filter", "Crop").forEach {
                Text(it, color = Ink)
            }
            Button(
                onClick = onDone,
                colors = ButtonDefaults.buttonColors(containerColor = Teal)
            ) { Text("Done", color = Color.White) }
        }
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters.chunked(3)) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (name in row) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (name == filter) Color(0xFFE3F4F1) else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).clickable { filter = name }
                        ) {
                            Text(
                                name,
                                modifier = Modifier.padding(12.dp),
                                color = if (name == filter) Teal else Ink,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("Back", color = Teal, modifier = Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            Text("Tags +", color = Muted)
        }
        Spacer(Modifier.height(12.dp))
        Text("Scan 2026-12-15", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF1F5F4)),
            contentAlignment = Alignment.Center
        ) {
            Text("Page 1 / 1", color = Muted)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("Add", "Edit", "Share", "To Word", "Sign").forEach {
                Text(it, color = Ink, fontSize = 14.sp)
            }
        }
    }
}
