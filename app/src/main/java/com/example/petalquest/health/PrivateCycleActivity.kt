package com.example.petalquest.health

import com.petalquest.core.ui.petalAmbient
import com.petalquest.core.ui.petalArrival
import com.petalquest.core.ui.PetalCard

import android.app.KeyguardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import com.petalquest.core.ui.applyScreenCapture
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import com.petalquest.core.ui.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import com.example.petalquest.ui.theme.PetalQuestTheme
import com.petalquest.core.health.CycleVault
import java.text.SimpleDateFormat
import java.util.*

/** Private journal UI; cloud access is limited to the explicit date-sharing controller. */
class PrivateCycleActivity : ComponentActivity() {
    companion object { const val EXTRA_OPEN_CONTROLS = "petal_cycle_controls" }
    private var controlsRoute = false
    private fun goToday() {
        startActivity(Intent(this, com.example.petalquest.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("teen_ui_page", "Today"))
        finish()
    }
    private enum class AuthenticationPurpose { UNLOCK, CONTROL_ENROLL }
    private var authenticationPurpose = AuthenticationPurpose.UNLOCK
    private lateinit var vault: CycleVault
    private lateinit var privateView: ComposeView
    private val sync by lazy { TeenHealthSync.getInstance(this) }
    private var acceptReplacement = false
    private var deviceCode by mutableStateOf("")
    private var busyLabel by mutableStateOf("Working…")
    @Volatile private var visible = false
    private var busy by mutableStateOf(false)
    private var epoch by mutableIntStateOf(0)
    private var unlocked by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var auth: CancellationSignal? = null
    @Volatile private var authAttempt = 0
    private var pendingAuth = false
    private var awaitingCredential = false
    private var exportTarget: Uri? = null
    private var exportReady by mutableStateOf(false)
    private val credential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val expected = awaitingCredential
        awaitingCredential = false
        if (expected && it.resultCode == RESULT_OK) { pendingAuth = true; if (visible) completeAuthentication() }
        else { authenticationPurpose = AuthenticationPurpose.UNLOCK; pendingAuth = false; exportTarget = null; clearPendingImport(); status = "Authentication cancelled." }
    }
    private val destination = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        exportTarget = it
        if (it != null) { if (visible) authenticate() else pendingExport = true }
    }
    private var importTarget: Uri? = null
    private var importReady by mutableStateOf(false)
    private var pendingImport = false
    private fun clearPendingImport() { importTarget = null; importReady = false; pendingImport = false }
    private val source = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        importTarget=it
        if(it!=null) { if(visible) authenticate() else pendingImport=true }
    }
    private var pendingExport = false
    private var externalDeparture = false
    override fun onCreate(savedInstanceState: Bundle?) {
        applyScreenCapture(window)
        super.onCreate(null)
        controlsRoute = intent.getBooleanExtra(EXTRA_OPEN_CONTROLS, false)
        if (android.os.Build.VERSION.SDK_INT >= 26) window.decorView.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        vault = CycleVault.getInstance(this)
        privateView = ComposeView(this).apply { isSaveEnabled = false; if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS }
        setContentView(privateView)
        lifecycleScope.launch {
            try { deviceCode = sync.deviceCode() } catch (_: Exception) { status = "Device controls unavailable." }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    try { sync.poll() } catch (_: Exception) { /* Retry without logging private information. */ }
                    delay(30_000L)
                }
            }
        }
    }
    override fun onStart() {
        super.onStart(); applyScreenCapture(window); visible = true
        sync.onInvalidated = { clearForParentWipe(it) }
        privateView.setContent { PetalQuestTheme { Surface(Modifier.fillMaxSize()) { key(epoch) { Screen() } } } }
        if (pendingAuth) completeAuthentication()
        if (pendingExport) { pendingExport = false; authenticate() }; if(pendingImport) { pendingImport=false; authenticate() }
    }
    override fun onStop() {
        visible = false
        sync.onInvalidated = null
        privateView.disposeComposition()
        if (!(externalDeparture && awaitingCredential)) { authenticationPurpose = AuthenticationPurpose.UNLOCK; pendingAuth = false; awaitingCredential = false }
        authAttempt++; auth?.cancel(); auth = null
        if (exportReady || !externalDeparture) { exportTarget = null; pendingExport = false }
        if(importReady || !externalDeparture) { importTarget=null; pendingImport=false }; importReady=false
        externalDeparture = false
        vault.lock(); sync.conflict.value=null; unlocked = false; exportReady = false; epoch++; status = ""
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); outState.clear() }
    override fun onDestroy() { auth?.cancel(); vault.lock(); exportTarget = null; super.onDestroy() }
    private fun clearForParentWipe(reason: String) {
        importTarget=null; importReady=false; pendingImport=false
        authenticationPurpose = AuthenticationPurpose.UNLOCK
        authAttempt++; auth?.cancel(); auth = null; pendingAuth = false; awaitingCredential = false
        privateView.disposeComposition(); unlocked = false; exportReady = false; exportTarget = null; pendingExport = false; epoch++
        if (visible) {
            privateView.setContent { PetalQuestTheme { Surface(Modifier.fillMaxSize()) { key(epoch) { Screen() } } } }
            status = reason
        }
    }
    private fun authenticate(replacement: Boolean = false, controls: Boolean = false) {
        busyLabel = "Checking device access…"; busy = true
        lifecycleScope.launch {
            try {
                val blocked = if (controls) null else sync.beforeUnlock(replacement)
                if (!visible) return@launch
                if (blocked != null) { clearPendingImport(); status = blocked; return@launch }
                acceptReplacement = replacement
                authenticationPurpose = if (controls) AuthenticationPurpose.CONTROL_ENROLL else AuthenticationPurpose.UNLOCK
                startPhoneAuthentication()
            } catch (_: Exception) { clearPendingImport(); if (visible) status = "Device controls could not be checked. Reconnect and try again." }
            finally { busy = false }
        }
    }
    private fun startPhoneAuthentication() {
        pendingAuth = false
        val manager = getSystemService(KeyguardManager::class.java)
        if (!manager.isDeviceSecure) { status = "Set a phone screen lock PIN or password in Android Settings before using this private log."; exportTarget = null; clearPendingImport(); return }
        try { if (authenticationPurpose == AuthenticationPurpose.UNLOCK) vault.prepareKey() } catch (_: Exception) { exportTarget = null; exportReady = false; pendingExport = false; clearPendingImport(); status = "Private storage is unavailable. Your phone lock or key may have changed. Open device controls in Settings, then ask a parent to clear this device’s health log."; return }
        if (Build.VERSION.SDK_INT >= 30) {
            auth?.cancel(); auth = CancellationSignal()
            val attempt = ++authAttempt
            BiometricPrompt.Builder(this).setTitle("Unlock private log")
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build().authenticate(auth!!, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (visible && attempt == authAttempt) { pendingAuth = true; completeAuthentication() }
                    }
                    override fun onAuthenticationError(code: Int, message: CharSequence) { if (attempt == authAttempt) { authenticationPurpose = AuthenticationPurpose.UNLOCK; exportTarget = null; clearPendingImport(); status = "Authentication cancelled or unavailable." } }
                })
        } else {
            @Suppress("DEPRECATION")
            val intent = manager.createConfirmDeviceCredentialIntent("Unlock private log", "Confirm your phone screen lock")
            if (intent != null) { awaitingCredential = true; externalDeparture = true; credential.launch(intent) } else { exportTarget = null; clearPendingImport(); status = "Phone authentication unavailable." }
        }
    }
    private fun completeAuthentication() {
        pendingAuth = false
        val attempt = authAttempt
        val purpose = authenticationPurpose
        authenticationPurpose = AuthenticationPurpose.UNLOCK
        busyLabel = "Opening private log…"; busy = true
        lifecycleScope.launch {
            try {
                if (purpose == AuthenticationPurpose.CONTROL_ENROLL) {
                    val result = sync.enrollControlsAuthenticated { visible && attempt == authAttempt }
                    if (visible && attempt == authAttempt) { status = result; deviceCode = sync.deviceCode() }
                    return@launch
                }
                sync.unlockAuthenticated(acceptReplacement) { visible && attempt == authAttempt }
                if (!visible || attempt != authAttempt) { vault.lock(); return@launch }
                importReady = importTarget != null
                exportReady = exportTarget != null
                unlocked = true; epoch++
            } catch (_: Exception) { vault.lock(); exportTarget = null; exportReady = false; pendingExport = false; clearPendingImport(); unlocked = false; if (visible) status = "Unable to open private data. Restore its family identity, reconnect, or ask a parent to clear this device’s health log if its key is unavailable." }
            finally { busy = false }
        }
    }
    @Composable private fun RestorePanel(generation: Long) {
        var passphrase by remember { mutableStateOf("") }
        var plan by remember { mutableStateOf<CycleVault.MergePlan?>(null) }
        var restoreIdentity by remember { mutableStateOf("") }
        var choices by remember { mutableStateOf<Map<String,Boolean>>(emptyMap()) }
        var belongs by remember { mutableStateOf(false) }
        var confirmApply by remember { mutableStateOf(false) }
        if(busy) { CircularProgressIndicator();Text(busyLabel);return }
        Text("Restore encrypted backup",style=MaterialTheme.typography.titleLarge)
        Text("Merge leaves unrelated local entries unchanged. Review every difference. Choosing a backup period replaces each listed conflicting local period. Restored pain entries do not trigger parent alerts. Connection is required before applying to check current access and deletion requests.")
        if(plan==null) {
            OutlinedTextField(passphrase,{passphrase=it},label={Text("Backup passphrase")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false),modifier=Modifier.fillMaxWidth())
            Button(shape=MaterialTheme.shapes.medium,enabled=passphrase.length in 12..1024,onClick={
                restoreIdentity=try { sync.restoreIdentity() } catch(_:Exception) { status="Sign in to this Teen family before importing."; return@Button }
                val secret=passphrase.toCharArray();passphrase="";val target=importTarget
                busy=true;busyLabel="Validating encrypted backup…"
                lifecycleScope.launch {
                    try {
                        val preview=withContext(Dispatchers.IO) {
                            check(visible && generation==vault.generation())
                            val bytes=contentResolver.openInputStream(target?:error("No file"))?.use { input ->
                                val output=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);var count=input.read(buffer)
                                while(count>=0) { if(output.size()+count>4*1024*1024) error("Too large");output.write(buffer,0,count);count=input.read(buffer) };output.toByteArray()
                            }?:error("Unavailable")
                            try { vault.previewMerge(generation,vault.readBackup(generation,String(bytes,Charsets.UTF_8),secret)) } finally { bytes.fill(0) }
                        }
                        if(visible && generation==vault.generation()) plan=preview
                    } catch(_:Exception) { if(visible) status="Backup could not be opened. Check its passphrase, format and size. No entries changed." }
                    finally { secret.fill('\u0000');busy=false }
                }
            }) { Text("Open backup for review") }
        } else {
            val current=plan!!
            Text("Backup: ${current.periodCount()} periods and ${current.observationCount()} daily entries. ${current.conflicts.size} conflicts.")
            current.conflicts.forEach { conflict ->
                PetalCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                    val conflictDetails=try { vault.describeConflict(generation,current,conflict) } catch(_:Exception) { listOf("Journal changed or locked. Cancel import and reopen the backup.") }
                    conflictDetails.forEach { Text(it) }
                    Text("Choice: ${choices[conflict]?.let { if(it) "Use backup" else "Keep local" } ?: "Unresolved"}")
                    TextButton(onClick={choices=choices+(conflict to false)}) { Text("Keep local") }
                    TextButton(onClick={choices=choices+(conflict to true)}) { Text("Use backup") }
                } }
            }
            Row { Checkbox(belongs,{belongs=it});Text("I confirm this backup belongs to the currently signed-in Teen.") }
            val consistent=try { vault.mergeChoicesConsistent(generation,current,choices) } catch(_:Exception) { false }
            if(!consistent) Text("These period choices affect the same local period. Choose Keep local for all linked conflicts, or Use backup for all of them. Nothing has changed.")
            Button(shape=MaterialTheme.shapes.medium,enabled=consistent && belongs && choices.size==current.conflicts.size,onClick={confirmApply=true}) { Text("Review merge confirmation") }
            if(confirmApply) AlertDialog(onDismissRequest={confirmApply=false},title={Text("Apply reviewed merge?")},text={Text("Only your selected backup entries will replace conflicts. Other entries remain. This writes the merged journal once. Previously exported files remain unchanged.")},confirmButton={TextButton(onClick={
                confirmApply=false;busy=true;busyLabel="Checking access and applying merge…"
                lifecycleScope.launch {
                    try { sync.applyRestore(restoreIdentity,generation,current,choices) { visible && generation==vault.generation() }; importReady=false;importTarget=null;epoch++;status="Backup merged on this phone. No restored pain alerts were sent." }
                    catch(_:Exception) { if(visible) status="Restore was not confirmed. Reconnect and reopen the backup for fresh review. A parent deletion or identity change can cancel restore." }
                    finally { busy=false }
                }
            }) { Text("Apply merge") }},dismissButton={TextButton(onClick={confirmApply=false}){Text("Cancel")}})
        }
        TextButton(onClick={passphrase="";plan=null;choices=emptyMap();importTarget=null;importReady=false}) { Text("Cancel import") }
    }
    @Composable private fun ControlsScreen() {
        Column(Modifier.fillMaxSize().petalAmbient().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            PetalScreenHeader("Device controls & recovery",trailing={TextButton(onClick={goToday()}){Text("Close")}})
            if(status.isNotBlank()) Text(status)

            if (deviceCode.isNotBlank()) Text("Teen device $deviceCode")
            Text("Parent device controls let a parent remotely delete this device’s health log. They do not open the journal or share period dates. Date sharing is enabled separately after health unlock. Phone authentication is required even if the health key is unavailable.")
            OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { authenticate(controls = true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Set up parent device controls") }
            OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { authenticate(replacement = true) }) { Text("Verify same-Teen replacement family session") }
            Text("If the private key is lost after a phone lock change, existing data cannot be recovered on this device. Ask a parent to clear this device’s health log.")
            if(!unlocked) Button(onClick={authenticate()}) { Text("Unlock sharing controls with phone lock") }
            val generation=vault.generation()
                            if(unlocked) { PetalSectionCard(title="Sharing & device controls") {
                if (deviceCode.isNotBlank()) Text("Teen device $deviceCode")
                Text("Parents can see shared period date ranges and estimates derived from those dates. Daily descriptions and notes stay private in the app. Pain recorded today at 7–10 can send a generic check-in alert without the pain score or notes. Parents can remotely delete this device's health log.")
                OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = {
                    busyLabel = "Enabling family date sharing…"; busy = true
                    lifecycleScope.launch {
                        try { if(visible && generation==vault.generation()) { val result=sync.enroll(); if(visible && generation==vault.generation()) status=result } } catch (_: Exception) { if(visible && generation==vault.generation()) status = "Date sharing could not be enabled. Check your Teen family session. A different Teen’s journal cannot be rebound." }
                        finally { busy = false }
                    }
                }) { Text("Enable family date sharing and remote parent controls") }
                Button(shape=MaterialTheme.shapes.medium,onClick = { vault.lock(); exportTarget = null; exportReady = false; pendingExport = false; unlocked = false; epoch++ }) { Text("Lock now") }
                } }

        }
    }
    @Composable private fun Screen() {
        BackHandler { goToday() }
        if (busy && !importReady) { Column(Modifier.fillMaxSize().petalAmbient().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp)) { CircularProgressIndicator(); Text(busyLabel) }; return }
        if(controlsRoute) { ControlsScreen(); return }
        if(!unlocked) {
            Box(Modifier.fillMaxSize().petalAmbient().windowInsetsPadding(WindowInsets.safeDrawing),contentAlignment=Alignment.Center) {
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    Image(painterResource(com.petalquest.core.ui.R.drawable.pq_cycle_lock_shine),"Unlock cycle with phone lock",Modifier.size(240.dp).clickable(role=Role.Button) { authenticate() })
                    if(status.isNotBlank()) Text(status,modifier=Modifier.padding(24.dp))
                }
            }
            return
        }
        val phone by sync.phoneAccess.collectAsState()
        LaunchedEffect(epoch) {
            try { sync.poll() } catch (_: Exception) { /* Offline access keeps the encrypted pause. */ }
        }
        var refresh by remember { mutableIntStateOf(0) }
        var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
        var section by remember { mutableStateOf("Calendar") }
        var selected by remember { mutableStateOf(today()) }
        LaunchedEffect(exportReady,importReady) { if(exportReady || importReady) section="Backup" }
        fun operation(action: () -> Unit): Boolean { return try { action(); refresh++; status = "Saved on this phone."; lifecycleScope.launch { try { sync.poll() } catch (_: Exception) { if (visible) status = "Saved on this phone. Family updates will retry while this app is open." } }; true } catch (_: Exception) { status = "Change could not be saved. Check dates and overlapping periods, then try again. Your saved entries have not been replaced."; false } }
        fun savePeriod(generation: Long, period: CycleVault.Period) {
            if(operation {
                check(phone == sync.phoneAccess.value)
                val saved = phone?.let { access ->
                    if (access.locked && period.endDate == null) {
                        period.afterPhoneLocks(access.locks, true)
                    } else period.reviewed(access.version)
                } ?: period
                vault.savePeriod(generation, saved)
            }) status = "Period dates saved on this phone. Open Calendar to see the recorded range."
        }
        Column(Modifier.fillMaxSize().petalAmbient().windowInsetsPadding(WindowInsets.safeDrawing)) {
            PetalScreenHeader("My cycle",trailing={TextButton(onClick={goToday()}){Text("Close")}})
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {

            run {
                val generation = vault.generation()
                val revision by sync.revision.collectAsState()
                val conflict by sync.conflict.collectAsState()
                conflict?.takeIf { it.generation==generation }?.let { item ->
                    PetalSectionCard(title="Cycle changed on both phones") {
                        Text("Parent · ${item.start} – ${item.end ?: "Ongoing"}")
                        Text("This phone · "+(item.local?.let { "${it.startDate} – ${it.endDate ?: "Ongoing"}" } ?: "Deleted"))
                        Text("Check for overlapping dates before choosing a version.")
                        listOf(true,false).forEach { shared ->
                            Button(onClick={confirm="Confirm these cycle dates?" to {
                                lifecycleScope.launch {
                                    try { sync.resolve(item,shared) }
                                    catch(_:Exception) { status="Check your connection and review the latest dates." }
                                }
                            }}) { Text(if(shared) "Use Parent dates" else "Keep this phone’s changes") }
                        }
                    }
                }
                val snapshot = remember(refresh, phone,revision) { try { vault.snapshot() } catch (_: Exception) { null } }
                val paused = snapshot?.periods?.firstOrNull { it.pausedThrough != null }
                if (paused != null && !importReady && !exportReady) {
                    val canReview = phone?.locked == false
                    var review by remember(paused.id, phone) { mutableStateOf(canReview) }
                    PetalSectionCard(title = "Period tracking paused") {
                        Text("Recorded through ${paused.pausedThrough}. No end date has been saved.")
                        if (canReview) TextButton(onClick = { review = true }) { Text("Review dates") }
                        else Text(if (phone == null) "Reconnect to check phone access." else "Review dates after phone access returns.")
                    }
                    if (review && canReview) AlertDialog(
                        onDismissRequest = { review = false },
                        title = { Text("Is your period still ongoing?") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("Tracking paused on ${paused.pausedThrough}. Confirm the start date and choose Ongoing or enter an end date.")
                                PeriodEditor(paused.startDate, paused, snapshot?.periods.orEmpty()) { period ->
                                    savePeriod(generation, period)
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { review = false }) { Text("Cancel") } }
                    )
                }
                val forecast = snapshot?.takeIf { paused == null }?.let { snap -> runCatching { CycleForecast.calculate(snap.periods.map { CycleDates(java.time.LocalDate.parse(it.startDate), it.endDate?.let(java.time.LocalDate::parse)) }, java.time.LocalDate.parse(today())) }.getOrNull() }
                forecast?.let { TeenCycleForecastBanner(it) }
                if(status.isNotBlank()) PetalSectionCard { Text(status) }
                if(importReady) { RestorePanel(generation); return@Column }
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Calendar","Cycle Details","Cycle History","Backup").forEach { target -> FilterChip(selected=section==target,onClick={section=target},label={Text(target)},colors=cycleChipColors(),modifier=Modifier.heightIn(min=48.dp)) } }
                if (exportReady) {
                    var passphrase by remember { mutableStateOf("") }
                    var repeated by remember { mutableStateOf("") }
                    Text("Final step: create your backup passphrase", style = MaterialTheme.typography.titleLarge)
                    Text("The file destination is selected. Enter the passphrase twice below, then tap Save encrypted export. A file chosen in the Android picker is not a completed backup until this step succeeds. Encrypt export with a separate passphrase. Keep it safe: it cannot be recovered. The destination may sync to cloud. Import merges entries after conflict review. A backup and its passphrase reveal all private notes; keep them separately.")
                    OutlinedTextField(passphrase, { passphrase = it }, label = { Text("Passphrase (12–1024 characters)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(repeated, { repeated = it }, label = { Text("Confirm passphrase") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth())
                    Button(shape=MaterialTheme.shapes.medium,enabled = passphrase.length in 12..1024 && passphrase == repeated, onClick = {
                        val target = exportTarget
                        val secret = passphrase.toCharArray(); passphrase = ""; repeated = ""
                        busyLabel = "Saving encrypted backup…"; busy = true; exportTarget = null; exportReady = false
                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    if (!visible || target == null || generation != vault.generation()) error("Locked")
                                    val encrypted = vault.exportEncrypted(generation, secret)
                                    if (!visible || generation != vault.generation()) error("Locked")
                                    contentResolver.openOutputStream(target, "wt")?.use { it.write(encrypted.toByteArray(Charsets.UTF_8)) } ?: error("Unavailable")
                                }
                                if (visible && generation == vault.generation()) status = "Encrypted export saved. Keep your passphrase separately."
                            } catch (_: Exception) {
                                if (visible && generation == vault.generation()) status = "Export could not be saved. Choose a destination and try again."
                            } finally { secret.fill('\u0000'); busy = false }
                        }
                    }) { Text("Save encrypted export") }
                    TextButton(onClick = { passphrase = ""; repeated = ""; exportTarget = null; exportReady = false }) { Text("Cancel export") }
                }
                if(section=="Calendar") {
                PetalSectionCard { MonthGrid(selected, snapshot?.periods ?: emptyList(), snapshot?.observations ?: emptyList(), forecast) { selected = it } }
                snapshot?.periods?.maxByOrNull { it.startDate }?.let { period -> PetalSectionCard(title="Last recorded period") { Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { Image(painterResource(com.petalquest.core.ui.R.drawable.pq_cycle),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant));Text("${period.startDate} – ${period.endDate ?: if (period.pausedThrough != null) "paused" else "ongoing"}") };if (period.pausedThrough == null) TextButton(onClick={selected=period.startDate;section="Cycle Details"}) { Text(if(period.endDate==null) "Record period end" else "Edit period dates") } } }
                Button(shape=MaterialTheme.shapes.medium,enabled=selected<=today(),onClick={section="Cycle Details"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Cycle Details") }
                }
                if(section=="Cycle Details") {
                val existingPeriod = snapshot?.periods?.firstOrNull { selected >= it.startDate && selected <= it.visibleThrough(today()) }
                if (paused == null || existingPeriod?.endDate != null) PetalSectionCard(title="Period dates") { Image(painterResource(com.petalquest.core.ui.R.drawable.pq_cycle),null,Modifier.size(24.dp),colorFilter=androidx.compose.ui.graphics.ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant));PeriodEditor(selected, existingPeriod, snapshot?.periods.orEmpty()) { period -> savePeriod(generation, period) } }
                PetalSectionCard { CycleDatePickerCard("Daily entry date",selected) { selected=it }; ObservationEditor(selected, snapshot?.observations?.firstOrNull { it.date == selected }) { operation { vault.saveObservation(generation, it) } } }
                }
                if(section=="Cycle History") {
                if(snapshot?.periods.isNullOrEmpty()) Text("No recorded cycles")
                snapshot?.periods?.sortedByDescending { it.startDate }?.forEach { period ->
                    key(period.id,period.startDate,period.endDate) {
                        var editing by remember { mutableStateOf(false) }
                        com.petalquest.core.ui.CycleRecordCard(period.startDate,period.endDate,period.pausedThrough!=null) { editing=true }
                        if(editing && period.pausedThrough==null) AlertDialog(onDismissRequest={editing=false},
                            title={Text(com.petalquest.core.ui.cycleTitle(period.startDate))},text={
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                PeriodEditor(period.startDate,period,snapshot?.periods.orEmpty()) {
                                    val previous=refresh
                                    savePeriod(generation,it)
                                    if(refresh!=previous) { selected=it.startDate;editing=false }
                                }
                                OutlinedButton(onClick={editing=false;confirm="Delete this period?" to { operation { vault.deletePeriod(generation,period.id) } }}) { Text("Delete period") }
                            }
                        },confirmButton={TextButton(onClick={editing=false}) { Text("Cancel") }})
                    }
                }
                snapshot?.observations?.sortedByDescending { it.date }?.forEach { observation ->
                    PetalSectionCard {
                    Text("Daily entry: ${observation.date}")
                    Text(listOfNotNull(observation.flow, observation.consistency, observation.pain?.let { "Pain $it/10" }, observation.painLocation, observation.symptoms.joinToString(", "), observation.notes).filter { it.isNotBlank() }.joinToString(" · "))
                    OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { selected = observation.date;section="Cycle Details" }) { Text("Edit this day") }
                    OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { confirm = "Delete this daily entry?" to { operation { vault.deleteObservation(generation, observation.date) } } }) { Text("Delete daily entry") }
                    }
                }
                }
                if(section=="Backup") { PetalSectionCard(title="Encrypted backups") {
                Text("Keep a cloud copy in your chosen private folder. Store the passphrase separately. A backup and its passphrase can reveal all private notes.")
                OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { confirm = "Choose an encrypted backup belonging to this Teen only. The phone will lock while choosing the file, then ask for authentication. No entries change before your merge confirmation." to { vault.lock(); unlocked=false; epoch++; externalDeparture=true; source.launch(arrayOf("application/json","text/plain","application/octet-stream")) } }) { Text("Import encrypted backup") }
                OutlinedButton(shape=MaterialTheme.shapes.medium,onClick = { confirm = "Export has three steps: 1. Tap Continue, choose a folder and tap Save in the Android file picker. 2. Unlock the private log again when prompted. 3. Enter and confirm a new backup passphrase, then tap Save encrypted export. The passphrase fields appear after you choose the file, not in this dialog. The destination may sync to cloud. Keep the passphrase separately; it cannot be recovered." to { vault.lock(); unlocked = false; epoch++; externalDeparture = true; destination.launch("private-cycle-log.json") } }) { Text("Export encrypted backup") }
                } }
            }
            }
            PetalNavigationBar(items=listOf(PetalNavItem("Today","Today",com.petalquest.core.ui.R.drawable.pq_nav_home),PetalNavItem("Quests","Quests",com.petalquest.core.ui.R.drawable.pq_nav_quest),PetalNavItem("Cycle","Cycle",com.petalquest.core.ui.R.drawable.pq_nav_cycle),PetalNavItem("Reminders","Reminders",com.petalquest.core.ui.R.drawable.pq_nav_bell),PetalNavItem("Rewards","Rewards",com.petalquest.core.ui.R.drawable.pq_nav_gift)),selectedKey="Cycle",onSelect={ target -> if(target!="Cycle") { startActivity(android.content.Intent(this@PrivateCycleActivity,com.example.petalquest.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("teen_ui_page",target));finish() } })
        }
        confirm?.let { dialog -> AlertDialog(onDismissRequest = { confirm = null }, title = { Text("Confirm") }, text = { Text(dialog.first) }, confirmButton = { TextButton(onClick = { confirm = null; dialog.second() }) { Text("Continue") } }, dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }) }
    }
}
private fun today() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("America/Costa_Rica") }.format(Date())
private fun parsed(value: String): Date? = try { SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false; timeZone = TimeZone.getTimeZone("UTC") }.let { if (value.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) it.parse(value) else null } } catch (_: Exception) { null }
private fun dayDistance(start: String, end: String) = ((parsed(end)!!.time - parsed(start)!!.time) / 86400000).toInt()
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun PeriodEditor(date: String, existing: CycleVault.Period?, periods: List<CycleVault.Period>, save: (CycleVault.Period) -> Unit) {
    var start by remember(date, existing) { mutableStateOf(existing?.startDate ?: date) }
    var end by remember(date, existing) { mutableStateOf(existing?.endDate ?: "") }
    var ongoing by remember(date, existing) { mutableStateOf(existing?.endDate == null) }
    var choosing by remember(date, existing) { mutableStateOf<String?>(null) }
    Text(if (existing == null) "Add period" else "Edit recorded period")
    CycleDateCard("Period start date",start) { choosing="start" }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = ongoing, onCheckedChange = { checked -> ongoing = checked; if (!checked && end.isBlank()) choosing = "end" })
        Text("Ongoing — no end date recorded")
    }
    CycleDateCard("Period end date",if(ongoing) "Ongoing" else end.ifBlank { "Select date" }) { choosing="end" }
    val datesValid = parsed(start) != null && start <= today() && (ongoing || (parsed(end) != null && end >= start && end <= today()))
    val overlaps = datesValid && periods.any { it.id != existing?.id && start <= (it.endDate ?: today()) && it.startDate <= (if(ongoing) today() else end) }
    if (!datesValid) Text("Choose an end date on or after the start date, no later than today, or select Ongoing.")
    if (overlaps) Text("These dates overlap a recorded period. Select a date within that period in Calendar to edit it.")
    Button(shape=MaterialTheme.shapes.medium,enabled = datesValid && !overlaps, onClick = { save(CycleVault.Period(existing?.id ?: UUID.randomUUID().toString(), start, if(ongoing) null else end)) }) { Text("Save period") }
    val context=LocalContext.current
    choosing?.let { target ->
        DisposableEffect(target) {
            val initial=if(target=="start") start else end.ifBlank { today() }
            val calendar=Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time=parsed(initial) ?: parsed(today())!! }
            val dialog=android.app.DatePickerDialog(context,{ _,year,month,day ->
                val chosen=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,day)
                if(chosen<=today() && (target!="end" || chosen>=start)) {
                    if(target=="start") start=chosen else { end=chosen; ongoing=false }
                }
                choosing=null
            },calendar.get(Calendar.YEAR),calendar.get(Calendar.MONTH),calendar.get(Calendar.DAY_OF_MONTH))
            dialog.datePicker.maxDate=System.currentTimeMillis()
            dialog.setOnDismissListener { choosing=null }
            dialog.apply { window?.let { applyScreenCapture(it) } }.show()
            onDispose { dialog.dismiss() }
        }
    }
}
@Composable private fun ObservationEditor(date: String, existing: CycleVault.Observation?, save: (CycleVault.Observation) -> Unit) {
    var flow by remember(date, existing) { mutableStateOf(existing?.flow ?: "") }
    var consistency by remember(date, existing) { mutableStateOf(existing?.consistency ?: "") }
    var pain by remember(date, existing) { mutableStateOf(existing?.pain?.toString() ?: "") }
    var location by remember(date, existing) { mutableStateOf(existing?.painLocation ?: "") }
    var symptoms by remember(date, existing) { mutableStateOf(existing?.symptoms?.joinToString(", ") ?: "") }
    var notes by remember(date, existing) { mutableStateOf(existing?.notes ?: "") }
    Text("Optional daily entry", style = MaterialTheme.typography.titleLarge)
    Text("Flow (subjective): ${flow.ifBlank { "unrecorded" }}")
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("", "spotting", "light", "moderate", "heavy").forEach { option ->
        FilterChip(selected=flow==option,onClick = { flow = option },label={ Text(option.ifBlank { "Unrecorded" }) }, colors=cycleChipColors(), modifier = Modifier.heightIn(min = 48.dp))
    } }
    OutlinedTextField(consistency, { consistency = it }, label = { Text("Consistency (your description)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(pain, { pain = it }, label = { Text("Pain 0–10 (optional)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(location, { location = it }, label = { Text("Pain location") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(symptoms, { symptoms = it }, label = { Text("Symptoms (comma separated)") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
    Button(shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.tertiary,contentColor=MaterialTheme.colorScheme.onTertiary),enabled = date <= today() && (pain.isBlank() || pain.toIntOrNull() in 0..10), onClick = { save(CycleVault.Observation(date, flow.ifBlank { null }, consistency.ifBlank { null }, pain.toIntOrNull(), location.ifBlank { null }, symptoms.split(',').map { it.trim() }.filter { it.isNotBlank() }, notes.ifBlank { null })) }) { Text("Save private entry") }
}
@Composable private fun MonthGrid(selected: String, periods: List<CycleVault.Period>, observations: List<CycleVault.Observation>, forecast: CycleForecastResult? = null, select: (String) -> Unit) {
    var month by remember { mutableStateOf(selected.substring(0,7)) }
    Text(SimpleDateFormat("MMMM yyyy", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(parsed("$month-01")!!), style = MaterialTheme.typography.titleMedium)
    Row { TextButton(onClick = { month = shiftMonth(month,-1) }) { Text("Previous month") }; TextButton(onClick = { month = shiftMonth(month,1) }) { Text("Next month") } }
    val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsed("$month-01")!! }
    val leading = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
    val count = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    Column(Modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth()) { listOf("M","T","W","T","F","S","S").forEach { day -> Box(Modifier.weight(1f),contentAlignment=Alignment.Center) { Text(day,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) } } }
    (0 until (leading + count + 6)/7).forEach { week -> Row(Modifier.fillMaxWidth()) { (0..6).forEach { column ->
        val day = week*7+column-leading+1
        Box(Modifier.weight(1f)) { if (day in 1..count) { val value = "$month-${day.toString().padStart(2,'0')}"; val recorded=periods.any { value >= it.startDate && value <= it.visibleThrough(today()) };TextButton(onClick = { select(value) }, shape=MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min=48.dp),colors=ButtonDefaults.textButtonColors(containerColor=if(recorded) if(MaterialTheme.colorScheme.background.luminance() < .5f) PetalPalette.HealthTint else MaterialTheme.colorScheme.tertiary.copy(alpha=.18f) else if(forecast?.contains(java.time.LocalDate.parse(value))==true) MaterialTheme.colorScheme.primary.copy(alpha=.10f) else androidx.compose.ui.graphics.Color.Transparent,contentColor=if(value==selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface), contentPadding = PaddingValues(0.dp)) { Text("$day" + (if (!recorded && forecast?.contains(java.time.LocalDate.parse(value))==true) "◦" else "") + (if (observations.any { it.date == value }) "•" else ""),style=MaterialTheme.typography.bodySmall) } } }
    } } }
    }
}
private fun shiftMonth(month: String, delta: Int): String = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsed("$month-01")!!; add(Calendar.MONTH,delta) }.let { SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(it.time) }

@Composable private fun cycleChipColors() = FilterChipDefaults.filterChipColors(containerColor=MaterialTheme.colorScheme.surfaceVariant,labelColor=MaterialTheme.colorScheme.onSurfaceVariant,selectedContainerColor=MaterialTheme.colorScheme.tertiary,selectedLabelColor=MaterialTheme.colorScheme.onTertiary)
@Composable private fun CycleDateCard(label: String,value: String,choose: () -> Unit) {
    FilledTonalButton(
        onClick = choose,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Icon(painterResource(com.example.petalquest.R.drawable.pq_cycle_date_calendar), contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.width(8.dp))
        Text("›", style = MaterialTheme.typography.titleLarge)
    }
}
@Composable private fun CycleDatePickerCard(label: String,value: String,select: (String) -> Unit) {
    val context=LocalContext.current
    var choosing by remember { mutableStateOf(false) }
    CycleDateCard(label,value) { choosing=true }
    if(choosing) DisposableEffect(value) {
        val calendar=Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time=parsed(value) ?: parsed(today())!! }
        val dialog=android.app.DatePickerDialog(context,{ _,year,month,day ->
            val chosen=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,day)
            if(chosen<=today()) select(chosen)
            choosing=false
        },calendar.get(Calendar.YEAR),calendar.get(Calendar.MONTH),calendar.get(Calendar.DAY_OF_MONTH))
        dialog.datePicker.maxDate=System.currentTimeMillis()
        dialog.setOnDismissListener { choosing=false }
        dialog.apply { window?.let { applyScreenCapture(it) } }.show()
        onDispose { dialog.dismiss() }
    }
}
