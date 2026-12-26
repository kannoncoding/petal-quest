package com.petalquest.core.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.petalquest.core.model.*
import com.petalquest.core.network.FamilyService
import com.petalquest.core.data.LocalData
import com.petalquest.core.data.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun FamilyAccessScreen(isParent: Boolean, config: ServiceConfig, localData: LocalData, modifier: Modifier = Modifier,
 teenContent: (@Composable (Membership, Session, FamilyService, suspend () -> String) -> Unit)? = null,
 parentContent: (@Composable (Membership, Session, FamilyService, suspend () -> String) -> Unit)? = null,
 parentRecovery: (@Composable () -> Unit)? = null,
 teenContentWithAccount: (@Composable (Membership, Session, FamilyService, suspend () -> String, @Composable () -> Unit) -> Unit)? = null,
 parentContentWithAccount: (@Composable (Membership, Session, FamilyService, suspend () -> String, @Composable () -> Unit) -> Unit)? = null,
 formatTimestamp: (String) -> String = { it }) {
 val scope = rememberCoroutineScope()
 val context = LocalContext.current
 val service = remember(config) { FamilyService(config) }
 var live by remember { mutableStateOf(config.available) }
 var session by remember { mutableStateOf<Session?>(null) }
 var sessionLoaded by remember { mutableStateOf(false) }
 var requiresReset by remember { mutableStateOf(false) }
 var memberships by remember { mutableStateOf(emptyList<Membership>()) }
 var email by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
 var code by remember { mutableStateOf("") }; var familyName by remember { mutableStateOf("") }
 var selectedFamily by remember { mutableStateOf("") }
 var message by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
 var issuedCode by remember { mutableStateOf("") }
 var membershipStale by remember { mutableStateOf(false) }
 suspend fun save(auth: AuthSession) { val next=Session(auth.userId,config.url,auth.accessToken,auth.refreshToken,auth.expiresAtEpochSeconds); withContext(Dispatchers.IO) { localData.activate(next) }; session=next }
 fun action(block: suspend () -> Unit) { if(busy) return; busy=true; issuedCode=""; scope.launch { message=""; try { block() } catch(e: CancellationException) { throw e } catch(e: Exception) { message=e.message ?: "Request failed. No change confirmed." } finally { busy=false } } }
 suspend fun token(): String {
  val current = session ?: error("Sign in first")
  if(current.expiresAtEpochSeconds <= System.currentTimeMillis()/1000+60) {
   val auth=service.refresh(current.refreshToken)
   val replacement=Session(auth.userId,config.url,auth.accessToken,auth.refreshToken,auth.expiresAtEpochSeconds)
   check(withContext(Dispatchers.IO) { localData.sessionStore().refreshIfCurrent(current,replacement) }) { "Session changed. Refresh family access." }
   session=withContext(Dispatchers.IO) { localData.sessionStore().read() }
  }
  return session!!.token
 }
 suspend fun reload() {
  val verified=service.memberships(token(),session!!.userId).filter { it.userId == session!!.userId && it.active }
  val current=session!!
  withContext(Dispatchers.IO) {
   val rows=org.json.JSONArray()
   verified.forEach { row -> rows.put(JSONObject().put("family_id",row.familyId).put("user_id",row.userId).put("role",row.role).put("actor_id",row.actorId).put("active",row.active).put("family_name",row.familyName)) }
   localData.family(current.userId,current.endpointId).cacheRemoteSnapshot(com.petalquest.core.data.FamilyRepository.CacheKind.FAMILY,"verified-memberships",JSONObject().put("memberships",rows).toString())
  }
  memberships=verified
  membershipStale=false
  if(selectedFamily !in memberships.map { it.familyId }) selectedFamily=memberships.firstOrNull()?.familyId.orEmpty()
  verified.firstOrNull { it.familyId==selectedFamily && it.role==(if(isParent) "parent" else "teen") }?.let { com.petalquest.core.sync.FamilySync.get()?.bind(it) }
 }
 LaunchedEffect(selectedFamily,membershipStale,memberships) {
  if(!membershipStale) memberships.firstOrNull { it.familyId==selectedFamily && it.role==(if(isParent) "parent" else "teen") }?.let { com.petalquest.core.sync.FamilySync.get()?.bind(it) }
 }
 LaunchedEffect(localData) {
  try {
   session = withContext(Dispatchers.IO) { localData.sessionStore().read()?.takeIf { it.endpointId == config.url } }
   session?.let { current ->
    memberships=withContext(Dispatchers.IO) {
     val cached=localData.family(current.userId,current.endpointId).cached(com.petalquest.core.data.FamilyRepository.CacheKind.FAMILY,"verified-memberships")
     val rows=cached?.let { JSONObject(it.canonicalPayload).optJSONArray("memberships") }
     if(rows==null) emptyList() else (0 until rows.length()).map { rows.getJSONObject(it) }.filter { it.optString("user_id")==current.userId && it.optBoolean("active") }.map { Membership(it.getString("family_id"),it.getString("user_id"),it.getString("role"),it.getString("actor_id"),true,it.getString("family_name")) }
    }
    selectedFamily=memberships.firstOrNull()?.familyId.orEmpty()
    membershipStale=memberships.isNotEmpty()
   }
  }
  catch(e: CancellationException) { throw e } catch(e: Exception) { requiresReset=true; message="Stored session could not be opened. Reset local family access to sign in again." }
  finally { sessionLoaded=true }
 }
 LaunchedEffect(sessionLoaded) {
  if(sessionLoaded && session != null && config.available && !requiresReset) {
   live=true
   action { reload() }
  }
 }
 val accountContent: @Composable () -> Unit = {
 Column(modifier.fillMaxSize().petalAmbient().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
  Text(if(isParent) "Parent account" else "Your family",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
  Text(if(session == null) { if(isParent) "Welcome back" else "Connect to your family" } else "Family settings",style=MaterialTheme.typography.headlineLarge)
  Text(if(isParent) "Manage your family’s quests and rewards." else "Your quests, progress and family connection.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  if(requiresReset) OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action { withContext(Dispatchers.IO) { localData.resetLocalFamilyAndSession() };session=null;memberships=emptyList();requiresReset=false;message="Local family access reset. Private health data retained." }}) { Text("Reset local family access") }
  if(!config.available) Text("Live access is disabled: this build has no local public service configuration.")
  if(!live) {
   Text(if(isParent) "Parents sign in, create a family, and share expiring invitation or teen pairing codes." else "Ask your parent for a teen pairing code. Live pairing requires anonymous sign-in to be enabled by the project administrator.")
  } else if(session==null) {
   if(isParent) {
    OutlinedTextField(email,{email=it},modifier=Modifier.fillMaxWidth(),label={Text("Email")},singleLine=true,shape=MaterialTheme.shapes.medium)
    OutlinedTextField(password,{password=it},modifier=Modifier.fillMaxWidth(),label={Text("Password")},visualTransformation=PasswordVisualTransformation(),singleLine=true,shape=MaterialTheme.shapes.medium)
    PetalSectionCard("Sign in to Petal Quest") { Text("Sign in to manage your family’s quests and rewards.") }
    Button(shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy && email.isNotBlank() && password.isNotBlank(),onClick={action { try { save(service.signIn(email.trim(),password)); reload() } finally { password="" } }}) {Text("Sign in")}
    parentRecovery?.invoke()
    Text("Use your parent account. For help signing in, contact the family administrator.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   } else {
    PetalSectionCard("Your family connection") { Text("Ask your parent for a pairing code to bring your quests, rewards and progress together.") }
    OutlinedTextField(code,{code=it},modifier=Modifier.fillMaxWidth(),label={Text("Parent's pairing code")},singleLine=true,shape=MaterialTheme.shapes.medium)
    Button(shape=MaterialTheme.shapes.medium,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy && code.isNotBlank(),onClick={action { save(service.anonymousSignIn()); val result=service.rpc("redeem_teen_pairing",token(),JSONObject().put("p_code",code.trim())); reload(); check(memberships.any { it.familyId==result.getString("family_id") && it.role=="teen" }) { "Membership could not be verified. Refresh family access." }; code=""; message="Connected. Membership loaded from service." }}) {Text("Connect to family")}
   }
  } else {
   PetalStatusBadge("Signed in",PetalStatusTone.Success)
   if(membershipStale) Text("Saved family access · current permissions will be checked by the service when requests are sent.")
   Button(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action { reload() }}) {Text("Refresh family access")}
   memberships.forEach { membership ->
    OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={selectedFamily=membership.familyId}) {Text((if(selectedFamily==membership.familyId) "✓ " else "") + membership.familyName + " · " + membership.role)}
   }
   if(memberships.isEmpty()) Text("No family membership yet.")
   if(isParent) {
    OutlinedTextField(familyName,{familyName=it},label={Text("Family name")})
    Button(shape=MaterialTheme.shapes.medium,enabled=!busy && familyName.isNotBlank(),onClick={action { service.rpc("create_family",token(),JSONObject().put("p_name",familyName.trim())); reload(); message="Family created." }}) {Text("Create family")}
    OutlinedTextField(code,{code=it},label={Text("Parent invitation code")})
    Button(shape=MaterialTheme.shapes.medium,enabled=!busy && code.isNotBlank(),onClick={action { val result=service.rpc("accept_parent_invite",token(),JSONObject().put("p_code",code.trim()));reload();check(memberships.any { it.familyId==result.getString("family_id") && it.role=="parent" }) { "Membership could not be verified. Refresh family access." };code="";message="Invitation accepted." }}) {Text("Accept parent invitation")}
    if(memberships.any { it.familyId==selectedFamily && it.role=="parent" }) {
     listOf("Invite parent" to "issue_parent_invite", "Pair teen" to "issue_teen_pairing").forEach { (label,rpc) ->
      Button(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action { val result=service.rpc(rpc,token(),JSONObject().put("p_family_id",selectedFamily));issuedCode=result.getString("code");message="Code expires: " + formatTimestamp(result.getString("expires_at")) }}) {Text(label)}
     }
    }
   } else if(memberships.isEmpty()) {
    OutlinedTextField(code,{code=it},label={Text("Parent's pairing code")})
    Button(shape=MaterialTheme.shapes.medium,enabled=!busy && code.isNotBlank(),onClick={action {val result=service.rpc("redeem_teen_pairing",token(),JSONObject().put("p_code",code.trim()));reload();check(memberships.any { it.familyId==result.getString("family_id") && it.role=="teen" }) { "Membership could not be verified. Refresh family access." };code="";message="Connected."}}) {Text("Connect to family")}
   }
   OutlinedButton(shape=MaterialTheme.shapes.medium,enabled=!busy,onClick={action { withContext(Dispatchers.IO) { com.petalquest.core.sync.FamilySync.get()?.logout() ?: localData.logout() }; session=null;memberships=emptyList();selectedFamily="";code="";password="";message="Signed out. Local family session cleared." }}) {Text("Sign out and clear local session")}
  }
  if(busy) CircularProgressIndicator()
  if(live && issuedCode.isNotBlank()) {
   Text("Share this code only with the intended family member.")
   Text(issuedCode)
   OutlinedButton(shape=MaterialTheme.shapes.medium,onClick={
    val clip=ClipData.newPlainText("Petal Quest family access code",issuedCode)
    clip.description.extras=PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE",true) }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
   }) { Text("Copy code") }
  }
  if(message.isNotBlank()) Text(message)
 }
 }
 val member=memberships.firstOrNull { it.familyId==selectedFamily && it.role==(if(isParent) "parent" else "teen") }
 val activeSession=session
 if(!sessionLoaded) {
  Box(modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.Center) { CircularProgressIndicator() }
 } else if(live && activeSession != null && member != null && !requiresReset) {
  Box(modifier.fillMaxSize()) {
  key(member.familyId,activeSession.userId,activeSession.generation,config.url) {
   if(isParent) {
    if(parentContentWithAccount != null) parentContentWithAccount(member,activeSession,service,{token()},accountContent)
    else if(parentContent != null) parentContent(member,activeSession,service,{token()})
    else accountContent()
   } else {
    if(teenContentWithAccount != null) teenContentWithAccount(member,activeSession,service,{token()},accountContent)
    else if(teenContent != null) teenContent(member,activeSession,service,{token()})
    else accountContent()
   }
  }
  }
 } else accountContent()
}
