package com.peretz.barkanshop

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Purple = Color(0xFF6A1B9A)
private val Green = Color(0xFF2E7D32)
private val Red = Color(0xFFC62828)

private fun parsePrice(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
private fun money(v: Double): String = String.format(Locale.US, "%,.2f", v)

@Composable
fun App(store: Store, rates: Rates, secrets: Secrets) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var ratesVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { rates.refreshIfNeeded() }
        ratesVersion++
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Purple, secondary = Color(0xFF1565C0))) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.ShoppingCart, null) }, label = { Text("השוואת מחיר") })
                    NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Info, null) }, label = { Text("מה המוצר?") })
                    NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.Settings, null) }, label = { Text("הגדרות") })
                }
            },
        ) { inner ->
            Column(
                Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UpdateBanner()
                // ratesVersion is read so screens redraw once fresh rates arrive
                if (ratesVersion >= 0) when (tab) {
                    0 -> CompareScreen(store, rates)
                    1 -> ExplainScreen(secrets, onOpenSettings = { tab = 2 })
                    else -> SettingsScreen(store, rates, secrets, onRatesChanged = { ratesVersion++ })
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun CurrencyPicker(store: Store, rates: Rates) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(store.currency.value) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            rates.currencies.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { store.setCurrency(c); open = false })
            }
        }
    }
}

// ---------- Screen 1: price comparison ----------

@Composable
private fun CompareScreen(store: Store, rates: Rates) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var local by rememberSaveable { mutableStateOf("") }
    var israel by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val cur = store.currency.value
    val localPrice = parsePrice(local)
    val ils = localPrice?.let { rates.toIls(it, cur) }
    val israelPrice = parsePrice(israel)

    Section("סריקת מוצר") {
        Button(
            onClick = {
                scope.launch {
                    when (val r = Scanner.scan(ctx)) {
                        is Scanner.Result.Code -> {
                            code = r.value
                            name = ""; source = ""; israel = ""
                            busy = true
                            val p = withContext(Dispatchers.IO) { Products.lookup(r.value) }
                            busy = false
                            if (p != null) {
                                name = p.title; source = p.source
                            } else if (!Products.isBarcode(r.value)) {
                                name = r.value.take(120)
                            } else {
                                Toast.makeText(ctx, "המוצר לא נמצא במאגרים. הקלד את שמו.", Toast.LENGTH_LONG).show()
                            }
                        }
                        is Scanner.Result.Failed -> Toast.makeText(ctx, r.message, Toast.LENGTH_SHORT).show()
                        Scanner.Result.Cancelled -> {}
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "מזהה מוצר..." else "📷 סרוק ברקוד / QR") }

        if (code.isNotEmpty()) Text("קוד: $code", fontSize = 12.sp, color = Color.Gray)
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("שם המוצר") }, modifier = Modifier.fillMaxWidth(),
        )
        if (source.isNotEmpty()) Text("זוהה דרך $source", fontSize = 12.sp, color = Color.Gray)
    }

    Section("מחיר כאן") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = local, onValueChange = { local = it },
                label = { Text("מחיר מקומי") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            CurrencyPicker(store, rates)
        }
        when {
            localPrice == null -> {}
            ils == null -> Text("אין שער המרה ל-$cur. בדוק חיבור לאינטרנט במסך ההגדרות.", color = Red)
            else -> Text("= ₪${money(ils)}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Purple)
        }
    }

    Section("מחיר בישראל") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { Search.zap(ctx, name) }, enabled = name.isNotBlank(), modifier = Modifier.weight(1f)) { Text("🔎 זאפ") }
            OutlinedButton(onClick = { Search.google(ctx, name) }, enabled = name.isNotBlank(), modifier = Modifier.weight(1f)) { Text("🔎 גוגל") }
        }
        OutlinedTextField(
            value = israel, onValueChange = { israel = it },
            label = { Text("המחיר שמצאת בישראל (₪)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        if (ils != null && israelPrice != null && israelPrice > 0) {
            Verdict(ils, israelPrice)
        }
        Button(
            onClick = {
                store.add(Check(System.currentTimeMillis(), code, name.trim(), localPrice, cur, ils, israelPrice))
                code = ""; name = ""; source = ""; local = ""; israel = ""
                Toast.makeText(ctx, "נשמר בהיסטוריה", Toast.LENGTH_SHORT).show()
            },
            enabled = name.isNotBlank() || localPrice != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("שמור והתחל מוצר חדש") }
    }

    if (store.history.isNotEmpty()) {
        Section("היסטוריה") {
            val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
            store.history.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name.ifBlank { c.code }, fontWeight = FontWeight.Medium)
                        val parts = listOfNotNull(
                            c.localPrice?.let { "${money(it)} ${c.currency}" },
                            c.ilsPrice?.let { "₪${money(it)}" },
                            c.israelPrice?.let { "בישראל ₪${money(it)}" },
                        )
                        Text(parts.joinToString(" · ") + "  ·  " + fmt.format(Date(c.time)), fontSize = 12.sp, color = Color.Gray)
                        if (c.ilsPrice != null && c.israelPrice != null && c.israelPrice > 0) Verdict(c.ilsPrice, c.israelPrice, small = true)
                    }
                    IconButton(onClick = { store.remove(c) }) { Icon(Icons.Default.Delete, "מחק", tint = Color.Gray) }
                }
            }
        }
    }
}

@Composable
private fun Verdict(abroadIls: Double, israelIls: Double, small: Boolean = false) {
    val diff = israelIls - abroadIls
    val pct = diff / israelIls * 100
    val (text, color) = when {
        diff > 0.005 -> "כאן זול יותר ב-₪${money(diff)} (${pct.toInt()}%)" to Green
        diff < -0.005 -> "בישראל זול יותר ב-₪${money(-diff)} (${(-pct).toInt()}%)" to Red
        else -> "אותו מחיר" to Color.DarkGray
    }
    Text(text, color = color, fontWeight = FontWeight.Bold, fontSize = if (small) 13.sp else 18.sp)
}

// ---------- Screen 2: what is this product? ----------

@Composable
private fun ExplainScreen(secrets: Secrets, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var productLine by rememberSaveable { mutableStateOf("") }
    var answer by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var product by remember { mutableStateOf<Product?>(null) }
    var photoUri by remember { mutableStateOf<android.net.Uri?>(null) }

    fun ask(jpeg: ByteArray?) {
        val key = secrets.apiKey
        if (key.isEmpty()) {
            error = "צריך להזין מפתח Claude במסך ההגדרות."
            return
        }
        busy = "Claude כותב הסבר..."
        error = ""
        scope.launch {
            try {
                answer = withContext(Dispatchers.IO) { Explain.run(key, code, product, jpeg) }
            } catch (e: Explain.ExplainError) {
                error = e.message ?: "שגיאה"
            } catch (e: Exception) {
                error = "שגיאה: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = ""
            }
        }
    }

    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) {
            val jpeg = Photos.jpeg(ctx, uri)
            if (jpeg == null) error = "לא הצלחתי לקרוא את התמונה." else ask(jpeg)
        }
    }

    Section("מה המוצר?") {
        Text("סורקים את הברקוד, ו-Claude מסביר בעברית מה זה. אם המוצר לא מזוהה, מצלמים את חזית האריזה.", color = Color.DarkGray, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        when (val r = Scanner.scan(ctx)) {
                            is Scanner.Result.Code -> {
                                code = r.value; answer = ""; error = ""
                                busy = "מזהה מוצר..."
                                product = withContext(Dispatchers.IO) { Products.lookup(r.value) }
                                busy = ""
                                productLine = product?.title ?: if (Products.isBarcode(r.value)) "לא נמצא במאגרים" else r.value.take(200)
                                if (product != null || !Products.isBarcode(r.value)) ask(null)
                                else error = "המוצר לא נמצא במאגרים. צלם את חזית האריזה כדי ש-Claude יזהה."
                            }
                            is Scanner.Result.Failed -> error = r.message
                            Scanner.Result.Cancelled -> {}
                        }
                    }
                },
                enabled = busy.isEmpty(),
                modifier = Modifier.weight(1f),
            ) { Text("📷 סרוק") }
            OutlinedButton(
                onClick = {
                    val uri = Photos.newUri(ctx)
                    photoUri = uri
                    takePhoto.launch(uri)
                },
                enabled = busy.isEmpty(),
                modifier = Modifier.weight(1f),
            ) { Text("🖼️ צלם מוצר") }
        }
        if (code.isNotEmpty()) Text("קוד: $code", fontSize = 12.sp, color = Color.Gray)
        if (productLine.isNotEmpty()) Text(productLine, fontWeight = FontWeight.Medium)
        if (busy.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(busy)
        }
        if (error.isNotEmpty()) {
            Text(error, color = Red)
            if (!secrets.hasApiKey) TextButton(onClick = onOpenSettings) { Text("למסך ההגדרות") }
        }
    }

    if (answer.isNotEmpty()) {
        Section("הסבר") {
            SelectionContainer { Text(answer, fontSize = 16.sp, lineHeight = 24.sp) }
            Text("נכתב על ידי Claude. מידע על רכיבים, אלרגנים וכשרות כדאי לבדוק גם על האריזה.", fontSize = 12.sp, color = Color.Gray)
        }
    }
}

// ---------- Settings ----------

@Composable
private fun SettingsScreen(store: Store, rates: Rates, secrets: Secrets, onRatesChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var keyInput by remember { mutableStateOf("") }
    var hasKey by remember { mutableStateOf(secrets.hasApiKey) }
    var refreshing by remember { mutableStateOf(false) }

    Section("מטבע מקומי") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("המטבע במדינה שבה אתה נמצא:")
            CurrencyPicker(store, rates)
        }
        val rate = rates.rates[store.currency.value]
        if (rate != null && rate > 0) Text("1 ${store.currency.value} = ₪${money(1 / rate)}", fontWeight = FontWeight.Medium)
        Text(
            if (rates.date.isEmpty()) "עוד לא הורדו שערים." else "שערי הבנק המרכזי האירופי מ-${rates.date}. מתעדכן פעם ביום.",
            fontSize = 12.sp, color = Color.Gray,
        )
        OutlinedButton(
            onClick = {
                refreshing = true
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { rates.refreshIfNeeded() }
                    refreshing = false
                    onRatesChanged()
                    if (!ok) Toast.makeText(ctx, "לא הצלחתי להוריד שערים", Toast.LENGTH_SHORT).show()
                }
            },
            enabled = !refreshing,
        ) { Text(if (refreshing) "מוריד..." else "רענן שערים") }
    }

    Section("מפתח Claude") {
        Text(
            if (hasKey) "✓ מפתח שמור בטלפון (מוצפן)." else "צריך מפתח API של Anthropic כדי לקבל הסברים על מוצרים.",
            color = if (hasKey) Green else Color.DarkGray,
        )
        OutlinedTextField(
            value = keyInput, onValueChange = { keyInput = it },
            label = { Text(if (hasKey) "מפתח חדש (להחלפה)" else "הדבק כאן את המפתח") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    secrets.apiKey = keyInput
                    keyInput = ""
                    hasKey = secrets.hasApiKey
                    Toast.makeText(ctx, "המפתח נשמר", Toast.LENGTH_SHORT).show()
                },
                enabled = keyInput.isNotBlank(),
            ) { Text("שמור") }
            if (hasKey) OutlinedButton(onClick = { secrets.apiKey = ""; hasKey = false }) { Text("מחק מפתח") }
        }
        Text(
            "המפתח נשמר רק בטלפון הזה ונשלח רק ל-Anthropic. כל הסבר עולה כמה סנטים, וכדאי להגדיר מגבלת הוצאה בחשבון Anthropic.",
            fontSize = 12.sp, color = Color.Gray,
        )
    }
}

/** Shown only when GitHub has a newer, properly signed version. */
@Composable
private fun UpdateBanner() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<Updater.Info?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        info = withContext(Dispatchers.IO) { runCatching { Updater.check() }.getOrNull() }
    }

    val u = info ?: return
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3C4))) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("יש גרסה חדשה: ${u.versionName}", Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val apk = withContext(Dispatchers.IO) {
                            runCatching { Updater.download(ctx, u) }.getOrNull()?.takeIf { Updater.verify(ctx, it) }
                        }
                        busy = false
                        when {
                            apk == null -> Toast.makeText(ctx, "ההורדה נכשלה, נסה שוב", Toast.LENGTH_LONG).show()
                            !Updater.install(ctx, apk) -> Toast.makeText(ctx, "אשר התקנה מהאפליקציה הזאת, חזור ולחץ שוב \"עדכן\"", Toast.LENGTH_LONG).show()
                        }
                    }
                },
            ) { Text(if (busy) "מוריד..." else "עדכן") }
        }
    }
}
