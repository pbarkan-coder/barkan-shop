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
fun App(store: Store, rates: Rates) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var ratesVersion by remember { mutableIntStateOf(0) }

    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        store.onDetected(Country.detect(ctx))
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
                    1 -> ProductInfoScreen()
                    else -> SettingsScreen(store, rates, onRatesChanged = { ratesVersion++ })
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

@Composable
private fun CountryPicker(store: Store) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val choice = store.countryChoice.value
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (choice.isBlank()) "אוטומטי" + (store.country.value.takeIf { it.isNotBlank() }?.let { " · ${Country.name(it)}" } ?: "") else Country.name(choice))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("אוטומטי (לפי הרשת)") }, onClick = {
                store.chooseCountry("", Country.detect(ctx)); open = false
            })
            Country.all.forEach { c ->
                DropdownMenuItem(
                    text = { Text("${Country.name(c)} · ${Country.currency(c)}") },
                    onClick = { store.chooseCountry(c, null); open = false },
                )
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

    val here = store.country.value
    if (here.isNotBlank() && here != "IL") {
        Text("📍 ${Country.name(here)} · ${store.currency.value}", color = Purple, fontWeight = FontWeight.Medium)
    }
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
                            } else if (r.value.startsWith("http")) {
                                name = ""
                                Toast.makeText(ctx, "זה קישור, לא ברקוד מוצר. הקלד את שם המוצר.", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(ctx, "המוצר לא נמצא במאגרים. אפשר לחפש את הקוד בגוגל או להקליד שם.", Toast.LENGTH_LONG).show()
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
        if (code.isNotEmpty() && source.isEmpty()) {
            OutlinedButton(onClick = { Search.about(ctx, Products.searchText(code)) }, modifier = Modifier.fillMaxWidth()) {
                Text("🔎 חפש את הקוד בגוגל (${Products.searchText(code).take(20)})")
            }
        }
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
private fun ProductInfoScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var product by remember { mutableStateOf<Product?>(null) }
    var notFound by rememberSaveable { mutableStateOf(false) }

    var photoUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photoUri
        if (ok && uri != null) {
            Search.lensPhoto(ctx, uri)
            Toast.makeText(ctx, "ב-Lens: לחץ \"הוסף לחיפוש\" והדבק את השאלה (כבר הועתקה)", Toast.LENGTH_LONG).show()
        }
    }

    Section("מה המוצר?") {
        Button(
            onClick = {
                val uri = Photos.newUri(ctx)
                photoUri = uri
                takePhoto.launch(uri)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("📷 צלם את פני המוצר") }
        Text(
            "התמונה נשלחת ל-Google Lens. כדי לקבל הסבר בעברית, לוחצים שם על \"הוסף לחיפוש\" ומדביקים את השאלה, שהאפליקציה כבר העתיקה:",
            color = Color.DarkGray, fontSize = 13.sp,
        )
        Text("\"${Search.LENS_QUESTION}\"", color = Purple, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        OutlinedButton(onClick = { Search.lens(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("🔍 Lens חי על המצלמה (גם לתרגום תוויות)") }
        Text("או לפי ברקוד, מהמאגרים הפתוחים:", color = Color.DarkGray, fontSize = 13.sp)
        OutlinedButton(
            onClick = {
                scope.launch {
                    when (val r = Scanner.scan(ctx)) {
                        is Scanner.Result.Code -> {
                            code = r.value; product = null; notFound = false
                            busy = true
                            product = withContext(Dispatchers.IO) { Products.lookup(r.value) }
                            busy = false
                            notFound = product == null
                        }
                        is Scanner.Result.Failed -> Toast.makeText(ctx, r.message, Toast.LENGTH_SHORT).show()
                        Scanner.Result.Cancelled -> {}
                    }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "מחפש..." else "📷 סרוק ברקוד / QR") }
        if (code.isNotEmpty()) Text("קוד: $code", fontSize = 12.sp, color = Color.Gray)
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }

    val p = product
    if (p != null) {
        Section(p.title) {
            if (p.details.isNotBlank()) {
                SelectionContainer { Text(p.details, fontSize = 15.sp, lineHeight = 22.sp) }
            } else {
                Text("במאגר יש רק את שם המוצר.", color = Color.DarkGray)
            }
            Text("מקור: ${p.source}", fontSize = 12.sp, color = Color.Gray)
            Button(onClick = { Search.explain(ctx, p.title) }, modifier = Modifier.fillMaxWidth()) { Text("📖 הסבר בעברית (גוגל)") }
            OutlinedButton(
                onClick = { Search.translate(ctx, p.title + "\n" + p.details) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("🌐 תרגם את הפרטים לעברית") }
        }
    } else if (notFound) {
        Section("לא נמצא במאגרים") {
            val q = Products.searchText(code)
            Text(
                if (Products.gtin(code) != null) "הברקוד לא נמצא במאגרים הפתוחים."
                else "זה קוד פנימי של החנות או קוד שאינו ברקוד מוצר (למשל תווית של רשת אופנה). חיפוש שלו בגוגל מוביל בדרך כלל לדף המוצר.",
                color = Color.DarkGray,
            )
            Text("נחפש: $q", fontSize = 13.sp, color = Purple)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Search.about(ctx, q) }, modifier = Modifier.weight(1f)) { Text("🔎 חפש בגוגל") }
                OutlinedButton(onClick = { Search.lens(ctx) }, modifier = Modifier.weight(1f)) { Text("🔍 Lens") }
            }
            if (!q.startsWith("http")) OutlinedButton(onClick = { Search.explain(ctx, q) }, modifier = Modifier.fillMaxWidth()) { Text("📖 הסבר בעברית") }
        }
    }
}

// ---------- Settings ----------

@Composable
private fun SettingsScreen(store: Store, rates: Rates, onRatesChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }

    Section("מדינה") {
        CountryPicker(store)
        val detected = remember { Country.detect(ctx) }
        Text(
            if (store.countryChoice.value.isBlank())
                "אוטומטי: לפי הרשת הסלולרית" + (detected?.let { " (עכשיו: ${Country.name(it)})" } ?: " (לא זוהתה רשת)")
            else "נבחר ידנית. בחר \"אוטומטי\" כדי לחזור לזיהוי לפי הרשת.",
            fontSize = 12.sp, color = Color.Gray,
        )
    }

    Section("מטבע מקומי") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("המטבע נקבע לפי המדינה, ואפשר לשנות:")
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


    Text("Barkan Shop · גרסה ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.fillMaxWidth())
}

/** Shown only when GitHub has a newer, properly signed version. */
@Composable
private fun UpdateBanner() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<Updater.Info?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Check again every time the app comes back to the screen, not only on a cold start
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var resumes by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumes++
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumes) {
        if (!busy) info = withContext(Dispatchers.IO) { runCatching { Updater.check() }.getOrNull() }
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
