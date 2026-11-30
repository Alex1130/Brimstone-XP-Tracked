package com.example.brimstonetracker

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class LogEntry(
    val timestamp: String,
    val message: String,
    val isPositive: Boolean
)

data class Hero(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val occupation: String = "",
    val level: Int = 1,
    val xp: Int = 0,
    val gold: Int = 0,
    val darkStone: Int = 0,
    val logs: List<LogEntry> = emptyList()
)

object PosseStorage {
    private const val PREFS_NAME = "brimstone_posse_prefs_v3"
    private const val KEY_HEROES = "heroes_json"

    fun heroesToJson(heroes: List<Hero>): String {
        val jsonArray = JSONArray()
        heroes.forEach { hero ->
            val logsArray = JSONArray()
            hero.logs.forEach { log ->
                logsArray.put(JSONObject().apply {
                    put("timestamp", log.timestamp)
                    put("message", log.message)
                    put("isPositive", log.isPositive)
                })
            }
            val obj = JSONObject().apply {
                put("id", hero.id)
                put("name", hero.name)
                put("occupation", hero.occupation)
                put("level", hero.level)
                put("xp", hero.xp)
                put("gold", hero.gold)
                put("darkStone", hero.darkStone)
                put("logs", logsArray)
            }
            jsonArray.put(obj)
        }
        return jsonArray.toString(2)
    }

    fun heroesFromJson(jsonString: String): List<Hero>? {
        return try {
            val jsonArray = JSONArray(jsonString)
            val list = mutableListOf<Hero>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val logsArray = obj.optJSONArray("logs") ?: JSONArray()
                val logs = mutableListOf<LogEntry>()
                for (j in 0 until logsArray.length()) {
                    val logObj = logsArray.getJSONObject(j)
                    logs.add(
                        LogEntry(
                            timestamp = logObj.optString("timestamp", ""),
                            message = logObj.getString("message"),
                            isPositive = logObj.optBoolean("isPositive", true)
                        )
                    )
                }
                list.add(
                    Hero(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.getString("name"),
                        occupation = obj.optString("occupation", ""),
                        level = obj.optInt("level", 1).coerceIn(1, 8),
                        xp = obj.optInt("xp", 0).coerceAtLeast(0),
                        gold = obj.optInt("gold", 0).coerceAtLeast(0),
                        darkStone = obj.optInt("darkStone", 0).coerceAtLeast(0),
                        logs = logs
                    )
                )
            }
            list.ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    fun saveHeroes(context: Context, heroes: List<Hero>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HEROES, heroesToJson(heroes))
            .apply()
    }

    fun loadHeroes(context: Context): List<Hero> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val jsonString = prefs.getString(KEY_HEROES, null) ?: return defaultHeroes()
        return heroesFromJson(jsonString) ?: defaultHeroes()
    }

    private fun defaultHeroes() = listOf(
        Hero(name = "Doc", occupation = "Gunslinger"),
        Hero(name = "Rico", occupation = "Bandido")
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PosseTrackerApp()
                }
            }
        }
    }
}

@Composable
fun PosseTrackerApp() {
    val context = LocalContext.current
var heroes by remember { mutableStateOf(PosseStorage.loadHeroes(context)) }
var selectedTabIndex by remember { mutableIntStateOf(0) }
var showAddDialog by remember { mutableStateOf(false) }
var showDeleteConfirmDialog by remember { mutableStateOf(false) }
var pendingImportHeroes by remember { mutableStateOf<List<Hero>?>(null) }
var newHeroNameInput by remember { mutableStateOf("") }
var newHeroOccupationInput by remember { mutableStateOf("") }
val snackbarHostState = remember { SnackbarHostState() }
val coroutineScope = rememberCoroutineScope()
fun updateHeroes(newList: List<Hero>) {
heroes = newList
PosseStorage.saveHeroes(context, newList)
}
fun updateActiveHero(transform: (Hero) -> Hero) {
val updated = heroes.mapIndexed { index, hero ->
if (index == selectedTabIndex) transform(hero) else hero
}
updateHeroes(updated)
}
val exportLauncher = rememberLauncherForActivityResult(
contract = ActivityResultContracts.CreateDocument("application/json")
) { uri: Uri? ->
if (uri != null) {
try {
context.contentResolver.openOutputStream(uri)?.use { output ->
output.write(PosseStorage.heroesToJson(heroes).toByteArray(Charsets.UTF_8))
}
coroutineScope.launch {
snackbarHostState.showSnackbar("Exported ${heroes.size} heroes!")
}
} catch (e: Exception) {
coroutineScope.launch {
snackbarHostState.showSnackbar("Export failed: ${e.localizedMessage}")
}
}
}
}
val importLauncher = rememberLauncherForActivityResult(
contract = ActivityResultContracts.OpenDocument()
) { uri: Uri? ->
if (uri != null) {
try {
val jsonText = context.contentResolver.openInputStream(uri)?.use { input ->
input.bufferedReader(Charsets.UTF_8).readText()
}
val parsedHeroes = jsonText?.let { PosseStorage.heroesFromJson(it) }
if (parsedHeroes != null) {
pendingImportHeroes = parsedHeroes
} else {
coroutineScope.launch {
snackbarHostState.showSnackbar("Invalid Brimstone party file.")
}
}
} catch (e: Exception) {
coroutineScope.launch {
snackbarHostState.showSnackbar("Import failed: ${e.localizedMessage}")
}
}
}
}
if (selectedTabIndex >= heroes.size) {
selectedTabIndex = (heroes.size - 1).coerceAtLeast(0)
}
val activeHero = heroes[selectedTabIndex]
Scaffold(
snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
) { innerPadding ->
Column(
modifier = Modifier
.fillMaxSize()
.padding(innerPadding)
) {
Row(
modifier = Modifier
.fillMaxWidth()
.padding(horizontal = 14.dp, vertical = 10.dp),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
Text(
text = "Brimstone Posse",
fontSize = 20.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onBackground
)
Row(
horizontalArrangement = Arrangement.spacedBy(4.dp),
verticalAlignment = Alignment.CenterVertically
) {
IconButton(
onClick = { importLauncher.launch(arrayOf("application/json", "/")) }
) {
Icon(
imageVector = Icons.Default.FolderOpen,
contentDescription = "Import Party",
tint = MaterialTheme.colorScheme.onSurfaceVariant
)
}
IconButton(
onClick = {
val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
exportLauncher.launch("brimstone_posse_$dateStr.json")
}
) {
Icon(
imageVector = Icons.Default.Save,
contentDescription = "Export Party",
tint = MaterialTheme.colorScheme.onSurfaceVariant
)
}
FilledTonalButton(
onClick = {
newHeroNameInput = ""
newHeroOccupationInput = ""
showAddDialog = true
},
contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
) {
Icon(Icons.Default.Add, contentDescription = "Add Hero", modifier = Modifier.size(18.dp))
Spacer(Modifier.width(4.dp))
Text("Hero")
}
}
}
ScrollableTabRow(
selectedTabIndex = selectedTabIndex,
edgePadding = 16.dp,
containerColor = MaterialTheme.colorScheme.surfaceVariant
) {
heroes.forEachIndexed { index, hero ->
Tab(
selected = selectedTabIndex == index,
onClick = { selectedTabIndex = index },
text = {
val displayName = hero.name.ifBlank { "Hero ${index + 1}" }
Text(
text = "$displayName (Lvl ${hero.level})",
fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal
)
}
)
}
}
HeroTrackerSheet(
hero = activeHero,
canDelete = heroes.size > 1,
onUpdateHero = { updated -> updateActiveHero { updated } },
onDeleteClick = { showDeleteConfirmDialog = true }
)
}
}
pendingImportHeroes?.let { importedList ->
AlertDialog(
onDismissRequest = { pendingImportHeroes = null },
title = { Text("Import Posse (${importedList.size} Heroes)?") },
text = {
val names = importedList.joinToString(", ") {
val occ = if (it.occupation.isNotBlank()) " - ${it.occupation}" else ""
"${it.name}$occ (Lvl ${it.level})"
}
Text("Choose whether to replace your current posse or merge:\n\n$names")
},
confirmButton = {
Button(
onClick = {
updateHeroes(importedList)
selectedTabIndex = 0
pendingImportHeroes = null
coroutineScope.launch {
snackbarHostState.showSnackbar("Imported ${importedList.size} heroes!")
}
}
) { Text("Replace Posse") }
},
dismissButton = {
Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
TextButton(
onClick = {
val merged = heroes + importedList.map { it.copy(id = UUID.randomUUID().toString()) }
updateHeroes(merged)
pendingImportHeroes = null
coroutineScope.launch {
snackbarHostState.showSnackbar("Merged ${importedList.size} heroes into posse!")
}
}
) { Text("Merge") }
TextButton(onClick = { pendingImportHeroes = null }) { Text("Cancel") }
}
}
)
}
if (showDeleteConfirmDialog) {
val displayName = activeHero.name.ifBlank { "this hero" }
AlertDialog(
onDismissRequest = { showDeleteConfirmDialog = false },
title = { Text("Remove $displayName?") },
text = {
Text("Are you sure you want to remove $displayName (Level ${activeHero.level}) from the posse?")
},
confirmButton = {
Button(
onClick = {
val removedHero = activeHero
val removedIndex = selectedTabIndex
val updated = heroes.filterIndexed { index, _ -> index != removedIndex }
updateHeroes(updated)
showDeleteConfirmDialog = false
coroutineScope.launch {
snackbarHostState.currentSnackbarData?.dismiss()
val result = snackbarHostState.showSnackbar(
message = "Removed $displayName",
actionLabel = "Undo",
duration = SnackbarDuration.Short
)
if (result == SnackbarResult.ActionPerformed) {
val restoreIndex = removedIndex.coerceIn(0, heroes.size)
val restoredList = heroes.toMutableList().apply {
add(restoreIndex, removedHero)
}
updateHeroes(restoredList)
selectedTabIndex = restoreIndex
}
}
},
colors = ButtonDefaults.buttonColors(
containerColor = Color(0xFFC62828),
contentColor = Color.White
)
) { Text("Remove") }
},
dismissButton = {
TextButton(onClick = { showDeleteConfirmDialog = false }) { Text("Cancel") }
}
)
}
if (showAddDialog) {
AlertDialog(
onDismissRequest = { showAddDialog = false },
title = { Text("Add Hero to Posse") },
text = {
Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
OutlinedTextField(
value = newHeroNameInput,
onValueChange = { newHeroNameInput = it },
label = { Text("Character Name") },
singleLine = true
)
OutlinedTextField(
value = newHeroOccupationInput,
onValueChange = { newHeroOccupationInput = it },
label = { Text("Occupation / Class") },
singleLine = true
)
}
},
confirmButton = {
Button(
onClick = {
val name = newHeroNameInput.trim().ifEmpty { "Hero ${heroes.size + 1}" }
val occupation = newHeroOccupationInput.trim()
val updated = heroes + Hero(name = name, occupation = occupation)
updateHeroes(updated)
selectedTabIndex = updated.lastIndex
showAddDialog = false
}
) { Text("Add") }
},
dismissButton = {
TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
}
)
}
}
@Composable
fun HeroTrackerSheet(
hero: Hero,
canDelete: Boolean,
onUpdateHero: (Hero) -> Unit,
onDeleteClick: () -> Unit
) {
val levelUpCosts = mapOf(
1 to 500, 2 to 1000, 3 to 2000, 4 to 3000,
5 to 4500, 6 to 6000, 7 to 8000
)
val denominations = listOf(1, 5, 10, 20, 100)
val focusManager = LocalFocusManager.current
var isSubtractXp by remember(hero.id) { mutableStateOf(false) }
var isSubtractGold by remember(hero.id) { mutableStateOf(false) }
var isEditingXp by remember(hero.id) { mutableStateOf(false) }
var xpEditBuffer by remember(hero.id) { mutableStateOf("") }
var isEditingGold by remember(hero.id) { mutableStateOf(false) }
var goldEditBuffer by remember(hero.id) { mutableStateOf("") }
val isMaxLevel = hero.level >= 8
val xpNeeded = levelUpCosts[hero.level] ?: 0
val canLevelUp = !isMaxLevel && hero.xp >= xpNeeded
fun appendLog(currentLogs: List<LogEntry>, message: String, isPositive: Boolean): List<LogEntry> {
val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
return (listOf(LogEntry(time, message, isPositive)) + currentLogs).take(15)
}
fun commitXpEdit() {
val parsed = xpEditBuffer.toIntOrNull()
if (parsed != null && parsed != hero.xp) {
val diff = parsed - hero.xp
val sign = if (diff > 0) "+" else ""
val logs = appendLog(hero.logs, "$sign$diff XP (Total: $parsed)", diff > 0)
onUpdateHero(hero.copy(xp = parsed, logs = logs))
}
isEditingXp = false
focusManager.clearFocus()
}
fun commitGoldEdit() {
val parsed = goldEditBuffer.toIntOrNull()
if (parsed != null && parsed != hero.gold) {
val diff = parsed - hero.gold
val label = if (diff > 0) "+$$diff Gold" else "-\$${-diff} Gold"
val logs = appendLog(hero.logs, "$label (Total: $$parsed)", diff > 0)
onUpdateHero(hero.copy(gold = parsed, logs = logs))
}
isEditingGold = false
focusManager.clearFocus()
}
Column(
modifier = Modifier
.fillMaxSize()
.verticalScroll(rememberScrollState())
.padding(16.dp),
verticalArrangement = Arrangement.spacedBy(12.dp)
) {
Card(
modifier = Modifier.fillMaxWidth(),
colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
) {
Column(
modifier = Modifier.padding(14.dp),
verticalArrangement = Arrangement.spacedBy(8.dp)
) {
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
Text(
text = "Recent Changes",
fontSize = 16.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurface
)
if (hero.logs.isNotEmpty()) {
TextButton(
onClick = { onUpdateHero(hero.copy(logs = emptyList())) },
contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
modifier = Modifier.height(28.dp)
) {
Text("Clear", fontSize = 12.sp)
}
}
}
Column(
modifier = Modifier
.fillMaxWidth()
.clip(RoundedCornerShape(8.dp))
.background(Color(0xFF121212))
.padding(10.dp)
.heightIn(min = 56.dp, max = 150.dp)
.verticalScroll(rememberScrollState()),
verticalArrangement = Arrangement.spacedBy(4.dp)
) {
if (hero.logs.isEmpty()) {
Text(
text = "No changes recorded yet.",
fontSize = 14.sp,
color = Color(0xFF888888),
modifier = Modifier.padding(vertical = 8.dp)
)
} else {
hero.logs.forEach { entry ->
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween
) {
Text(
text = entry.message,
fontSize = 14.sp,
fontWeight = FontWeight.Medium,
color = if (entry.isPositive) Color(0xFF66BB6A) else Color(0xFFEF5350)
)
Text(
text = entry.timestamp,
fontSize = 12.sp,
color = Color(0xFF888888)
)
}
}
}
}
}
}
Card(
modifier = Modifier.fillMaxWidth(),
colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
) {
Column(
modifier = Modifier.padding(14.dp),
verticalArrangement = Arrangement.spacedBy(10.dp)
) {
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
if (isEditingXp) {
OutlinedTextField(
value = xpEditBuffer,
onValueChange = { if (it.all { c -> c.isDigit() }) xpEditBuffer = it },
label = { Text("XP") },
singleLine = true,
keyboardOptions = KeyboardOptions(
keyboardType = KeyboardType.Number,
imeAction = ImeAction.Done
),
keyboardActions = KeyboardActions(onDone = { commitXpEdit() }),
modifier = Modifier.width(150.dp)
)
} else {
TextButton(
onClick = {
xpEditBuffer = hero.xp.toString()
isEditingXp = true
},
contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
) {
Text(
text = "XP: ${hero.xp}",
fontSize = 19.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurface
)
}
}
ModeToggleButton(
isSubtract = isSubtractXp,
onToggle = { isSubtractXp = !isSubtractXp }
)
}
DenominationRow(
values = denominations,
isSubtract = isSubtractXp,
prefix = "",
onSelect = { amount ->
if (isEditingXp) isEditingXp = false
val delta = if (isSubtractXp) -amount else amount
val newXp = (hero.xp + delta).coerceAtLeast(0)
val actualChange = newXp - hero.xp
if (actualChange != 0) {
val sign = if (actualChange > 0) "+" else ""
val logs = appendLog(hero.logs, "$sign$actualChange XP (Total: $newXp)", actualChange > 0)
onUpdateHero(hero.copy(xp = newXp, logs = logs))
}
}
)
}
}
Card(
modifier = Modifier.fillMaxWidth(),
colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
) {
Column(
modifier = Modifier.padding(14.dp),
verticalArrangement = Arrangement.spacedBy(10.dp)
) {
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
if (isEditingGold) {
OutlinedTextField(
value = goldEditBuffer,
onValueChange = { if (it.all { c -> c.isDigit() }) goldEditBuffer = it },
label = { Text("Gold ($)") },
singleLine = true,
keyboardOptions = KeyboardOptions(
keyboardType = KeyboardType.Number,
imeAction = ImeAction.Done
),
keyboardActions = KeyboardActions(onDone = { commitGoldEdit() }),
modifier = Modifier.width(150.dp)
)
} else {
TextButton(
onClick = {
goldEditBuffer = hero.gold.toString()
isEditingGold = true
},
contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
) {
Text(
text = "Gold: \$${hero.gold}",
fontSize = 19.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurface
)
}
}
ModeToggleButton(
isSubtract = isSubtractGold,
onToggle = { isSubtractGold = !isSubtractGold }
)
}
DenominationRow(
values = denominations,
isSubtract = isSubtractGold,
prefix = "$",
onSelect = { amount ->
if (isEditingGold) isEditingGold = false
val delta = if (isSubtractGold) -amount else amount
val newGold = (hero.gold + delta).coerceAtLeast(0)
val actualChange = newGold - hero.gold
if (actualChange != 0) {
val label = if (actualChange > 0) "+$$actualChange Gold" else "-\$${-actualChange} Gold"
val logs = appendLog(hero.logs, "$label (Total: $$newGold)", actualChange > 0)
onUpdateHero(hero.copy(gold = newGold, logs = logs))
}
}
)
}
}
Card(
modifier = Modifier.fillMaxWidth(),
colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
) {
Row(
modifier = Modifier
.fillMaxWidth()
.padding(horizontal = 14.dp, vertical = 10.dp),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
Text(
text = "Dark Stone: ${hero.darkStone}",
fontSize = 18.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurface
)
Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
FilledTonalButton(
onClick = {
if (hero.darkStone > 0) {
val newDs = hero.darkStone - 1
val logs = appendLog(hero.logs, "-1 Dark Stone (Total: $newDs)", false)
onUpdateHero(hero.copy(darkStone = newDs, logs = logs))
}
},
colors = ButtonDefaults.filledTonalButtonColors(
containerColor = Color(0xFF4A1C1C),
contentColor = Color(0xFFFF8A80)
)
) { Text("-1", fontWeight = FontWeight.Bold) }
FilledTonalButton(
onClick = {
val newDs = hero.darkStone + 1
val logs = appendLog(hero.logs, "+1 Dark Stone (Total: $newDs)", true)
onUpdateHero(hero.copy(darkStone = newDs, logs = logs))
},
colors = ButtonDefaults.filledTonalButtonColors(
containerColor = Color(0xFF1B3B24),
contentColor = Color(0xFF81C784)
)
) { Text("+1", fontWeight = FontWeight.Bold) }
}
}
}
Card(
modifier = Modifier.fillMaxWidth(),
colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
) {
Column(
modifier = Modifier.padding(14.dp),
verticalArrangement = Arrangement.spacedBy(10.dp)
) {
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
Text(
text = "Hero Details",
fontSize = 15.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurfaceVariant
)
if (canDelete) {
TextButton(
onClick = onDeleteClick,
colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFEF5350)),
contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
modifier = Modifier.height(30.dp)
) {
Icon(
Icons.Default.Delete,
contentDescription = "Remove Hero",
modifier = Modifier.size(16.dp)
)
Spacer(Modifier.width(4.dp))
Text("Remove Hero", fontSize = 13.sp)
}
}
}
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.SpaceBetween,
verticalAlignment = Alignment.CenterVertically
) {
Column {
Text(
text = if (isMaxLevel) "Hero Level 8 (MAX)" else "Hero Level ${hero.level}",
fontSize = 17.sp,
fontWeight = FontWeight.Bold,
color = MaterialTheme.colorScheme.onSurface
)
Text(
text = if (isMaxLevel) "Maximum level reached" else "Next level: ${hero.xp} / $xpNeeded XP",
fontSize = 13.sp,
color = MaterialTheme.colorScheme.onSurfaceVariant
)
}
if (!isMaxLevel) {
Button(
onClick = {
val newLvl = hero.level + 1
val newXp = hero.xp - xpNeeded
val logs = appendLog(hero.logs, "Leveled up to Lvl $newLvl (-$xpNeeded XP)", false)
onUpdateHero(hero.copy(xp = newXp, level = newLvl, logs = logs))
},
enabled = canLevelUp,
contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
) {
Text(
text = if (canLevelUp) "Level Up! (-$xpNeeded XP)" else "Need ${xpNeeded - hero.xp} XP",
fontWeight = FontWeight.Bold,
fontSize = 13.sp
)
}
}
}
HorizontalDivider(color = Color.DarkGray)
OutlinedTextField(
value = hero.name,
onValueChange = { onUpdateHero(hero.copy(name = it)) },
label = { Text("Character Name") },
singleLine = true,
modifier = Modifier.fillMaxWidth()
)
OutlinedTextField(
value = hero.occupation,
onValueChange = { onUpdateHero(hero.copy(occupation = it)) },
label = { Text("Occupation / Class") },
placeholder = { Text("e.g., Gunslinger, Bandido, Lawman") },
singleLine = true,
modifier = Modifier.fillMaxWidth()
)
}
}
}
}
@Composable
fun ModeToggleButton(isSubtract: Boolean, onToggle: () -> Unit) {
Button(
onClick = onToggle,
colors = ButtonDefaults.buttonColors(
containerColor = if (isSubtract) Color(0xFFC62828) else Color(0xFF2E7D32),
contentColor = Color.White
),
contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
) {
Text(
text = if (isSubtract) "Mode: - SUB" else "Mode: + ADD",
fontWeight = FontWeight.Bold,
fontSize = 13.sp
)
}
}
@Composable
fun DenominationRow(
values: List<Int>,
isSubtract: Boolean,
prefix: String,
onSelect: (Int) -> Unit
) {
val sign = if (isSubtract) "-" else "+"
val containerColor = if (isSubtract) Color(0xFF4A1C1C) else Color(0xFF1B3B24)
val contentColor = if (isSubtract) Color(0xFFFF8A80) else Color(0xFF81C784)
Row(
modifier = Modifier.fillMaxWidth(),
horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
values.forEach { value ->
FilledTonalButton(
onClick = { onSelect(value) },
colors = ButtonDefaults.filledTonalButtonColors(
containerColor = containerColor,
contentColor = contentColor
),
contentPadding = PaddingValues(horizontal = 2.dp),
modifier = Modifier.weight(1f)
) {
Text(
text = "$sign$prefix$value",
fontSize = 12.sp,
fontWeight = FontWeight.Bold,
maxLines = 1
)
}
}
}
}
