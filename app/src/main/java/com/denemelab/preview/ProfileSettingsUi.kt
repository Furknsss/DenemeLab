package com.denemelab.preview

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = DlColors.Ink
private val Muted = DlColors.Muted
private val Border = DlColors.Border
private val Paper = DlColors.Surface
private val Subtle = DlColors.Subtle

@Composable
fun ProfileTopBar(
    title: String,
    profile: StudentProfile,
    showAddExam: Boolean,
    showAddQuestion: Boolean,
    onAddExam: () -> Unit,
    onAddQuestion: () -> Unit,
    onProfile: () -> Unit,
    onSettings: () -> Unit,
    chrome: ProPalette = ProPalette.of(ProAppearance.LIGHT),
    appearance: ProAppearance = ProAppearance.LIGHT,
    onAppearance: ((ProAppearance)->Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 19.dp, end = 14.dp, top = 16.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_denemelab),
            contentDescription = "DenemeLab",
            modifier = Modifier.size(38.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "DenemeLab",
                color = chrome.ink,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(title, color = chrome.muted, fontSize = 10.sp, maxLines = 1)
        }
        if (showAddExam || showAddQuestion) {
            Surface(
                onClick = if (showAddExam) onAddExam else onAddQuestion,
                shape = CircleShape,
                color = chrome.ink
            ) {
                Icon(
                    Icons.Rounded.Add,
                    "Ekle",
                    tint = chrome.background,
                    modifier = Modifier
                        .padding(9.dp)
                        .size(18.dp)
                )
            }
            Spacer(Modifier.width(9.dp))
        }
        Box {
            Row(
                Modifier
                    .clickable { expanded = true }
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(profile.pictureUri, 37)
                Spacer(Modifier.width(6.dp))
                Text(
                    profile.displayName,
                    color = chrome.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 78.dp)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = chrome.panel
            ) {
                DropdownMenuItem(
                    text = { Text("Profilim", color = chrome.ink) },
                    leadingIcon = { Icon(Icons.Rounded.Person, null, tint = chrome.ink) },
                    onClick = { expanded = false; onProfile() }
                )
                DropdownMenuItem(
                    text = { Text("Ayarlar", color = chrome.ink) },
                    leadingIcon = { Icon(Icons.Rounded.Settings, null, tint = chrome.ink) },
                    onClick = { expanded = false; onSettings() }
                )
                if(onAppearance != null) {
                    HorizontalDivider(color=chrome.line)
                    ProAppearance.entries.forEach { mode ->
                        DropdownMenuItem(text={Text((if(mode==appearance)"✓ " else "")+mode.label+" tema",color=chrome.ink)},onClick={expanded=false;onAppearance(mode)})
                    }
                }
            }
        }
    }
}

@Composable
private fun Avatar(pictureUri: String, diameter: Int) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Subtle = dl.Subtle

    val context = LocalContext.current
    val resolvedModel: Any? = remember(pictureUri) {
        val trimmed = pictureUri.trim()
        when {
            trimmed.isEmpty() -> null
            trimmed.startsWith("content://") || trimmed.startsWith("file://") -> Uri.parse(trimmed)
            trimmed.startsWith("/") -> File(trimmed).takeIf { it.isFile }
            else -> AppImageStorage.resolveFile(context, trimmed) ?: Uri.parse(trimmed)
        }
    }
    Box(
        Modifier
            .size(diameter.dp)
            .clip(CircleShape)
            .background(Subtle),
        contentAlignment = Alignment.Center
    ) {
        if (resolvedModel == null) {
            Icon(
                Icons.Rounded.Person,
                "Profil fotoğrafı",
                tint = Ink,
                modifier = Modifier.size((diameter * 0.62f).dp)
            )
        } else {
            AsyncImage(
                model = resolvedModel,
                contentDescription = "Profil fotoğrafı",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
fun StudentProfileDialog(
    initial: StudentProfile,
    onDismiss: () -> Unit,
    onSave: (StudentProfile) -> Unit,
    onPickTarget: () -> Unit
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Muted = dl.Muted
    val Paper = dl.Surface
    val Subtle = dl.Subtle

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var firstName by remember(initial) { mutableStateOf(initial.firstName) }
    var surname by remember(initial) { mutableStateOf(initial.surname) }
    var grade by remember(initial) { mutableStateOf(initial.grade) }
    var avatarUri by remember(initial) { mutableStateOf(initial.pictureUri) }
    var isCopyingAvatar by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            isCopyingAvatar = true
            scope.launch {
                val copiedPath = withContext(Dispatchers.IO) {
                    AppImageStorage.copyUriToInternal(
                        context = context,
                        uri = uri,
                        subdir = "profile-avatars",
                        maxSidePx = 768,
                        quality = 90
                    )
                }
                isCopyingAvatar = false
                if (copiedPath != null) {
                    if (avatarUri.isNotBlank() &&
                        avatarUri != copiedPath &&
                        !avatarUri.startsWith("content://") &&
                        !avatarUri.startsWith("file://")
                    ) {
                        AppImageStorage.deleteFile(context, avatarUri)
                    }
                    avatarUri = copiedPath
                } else {
                    Toast.makeText(context, "Profil fotoğrafı kaydedilemedi.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isCopyingAvatar) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(27.dp),
            color = Paper,
            modifier = Modifier.fillMaxWidth(0.93f)
        ) {
            Column(
                Modifier
                    .padding(22.dp)
                    .heightIn(max = 610.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Profilim", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(5.dp))
                Text("DenemeLab'ı kendine göre düzenle.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(23.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(avatarUri, 68)
                    Spacer(Modifier.width(15.dp))
                    Surface(
                        color = Subtle,
                        shape = CircleShape,
                        enabled = !isCopyingAvatar,
                        onClick = { picker.launch("image/*") }
                    ) {
                        Text(
                            if (isCopyingAvatar) "Yükleniyor..." else "Fotoğraf seç",
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            color = Ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (avatarUri.isNotBlank() && !isCopyingAvatar) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { avatarUri = "" }) {
                            Text("Kaldır", color = dl.Negative, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    firstName,
                    { firstName = it },
                    label = { Text("Ad") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    surname,
                    { surname = it },
                    label = { Text("Soyad") },
                    singleLine = true,
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Text("Eğitim durumun", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    listOf("9. sınıf", "10. sınıf", "11. sınıf", "12. sınıf", "Mezun").forEach { option ->
                        Surface(
                            onClick = { grade = option },
                            color = if (grade == option) Ink else Subtle,
                            shape = CircleShape
                        ) {
                            Text(
                                option,
                                Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                color = if (grade == option) dl.OnInk else Ink,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(23.dp))
                Surface(
                    color = Subtle,
                    shape = RoundedCornerShape(15.dp),
                    enabled = !isCopyingAvatar,
                    onClick = {
                        onSave(StudentProfile(firstName.trim(), surname.trim(), grade, avatarUri))
                        onPickTarget()
                    }
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Hedef üniversitem ve bölümüm",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = Ink
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("Resmî program kataloğundan seç", fontSize = 11.sp, color = Muted)
                        }
                        Text("Seç →", fontSize = 12.sp, color = Ink)
                    }
                }
                Spacer(Modifier.height(22.dp))
                Surface(
                    color = Ink,
                    shape = RoundedCornerShape(16.dp),
                    enabled = !isCopyingAvatar,
                    onClick = { onSave(StudentProfile(firstName.trim(), surname.trim(), grade, avatarUri)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Bilgilerimi kaydet",
                        Modifier.padding(vertical = 15.dp),
                        color = Paper,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
                TextButton(
                    onClick = { if (!isCopyingAvatar) onDismiss() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Vazgeç", color = Muted)
                }
            }
        }
    }
}

@Composable
fun DenemeLabSettingsDialog(
    reduceMotion: Boolean,
    onMotionChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onExportBackup: (() -> Unit)? = null,
    onShareBackup: (() -> Unit)? = null,
    onImportBackup: (() -> Unit)? = null,
    onBackupRestored: ((BackupSummary) -> Unit)? = null,
    onCloudChanged: () -> Unit = {}
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Muted = dl.Muted
    val Border = dl.Border
    val Paper = dl.Surface
    val Subtle = dl.Subtle

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isWorking = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    BackupManager.exportToUri(context, uri)
                }
                isWorking = false
                res.onSuccess { summary ->
                    val msg = "Yedek kaydedildi: ${summary.examCount} deneme, ${summary.questionCount} soru."
                    statusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    val msg = err.message ?: "Yedek kaydedilemedi."
                    statusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val recoveryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isWorking = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    BackupManager.exportArchiveRecoveryToUri(context, uri)
                }
                isWorking = false
                statusMessage = result.fold(
                    onSuccess = { "Ham arşiv kurtarma kopyası kaydedildi." },
                    onFailure = { it.message ?: "Kurtarma kopyası kaydedilemedi." }
                )
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isWorking = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    BackupManager.importFromUri(context, uri, merge = true)
                }
                isWorking = false
                res.onSuccess { summary ->
                    val msg = "Yedek birleştirildi: ${summary.examCount} deneme, ${summary.questionCount} soru."
                    statusMessage = msg
                    onBackupRestored?.invoke(summary)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    val msg = err.message ?: "Yedek dosyası okunamadı."
                    statusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isWorking) onDismiss() },
        title = { Text("Ayarlar", color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hareketleri azalt", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Ekran geçişlerini ve büyüme animasyonlarını kapat.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                    Switch(checked = reduceMotion, onCheckedChange = onMotionChanged)
                }

                HorizontalDivider(color = Border)

                Text(
                    "Veri Yedekleme & Kurtarma (JSON)",
                    color = Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Deneme ve hedef kayıtlarını JSON olarak aktar. Birleştirmede mevcut denemeler silinmez; çakışan kimlikler reddedilir. Eski kayıt alanları da korunur. Fotoğraf dosyaları bu JSON yedeğine dahil değildir.",
                    color = Muted,
                    fontSize = 11.sp
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = {
                            if (onExportBackup != null) {
                                onExportBackup()
                            } else {
                                exportLauncher.launch(BackupManager.defaultBackupFileName())
                            }
                        },
                        enabled = !isWorking,
                        color = Ink,
                        contentColor = dl.OnInk,
                        shape = RoundedCornerShape(13.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Yedeği Dosyaya Kaydet (JSON)",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(13.dp),
                            color = dl.OnInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Surface(
                        onClick = {
                            if (onShareBackup != null) {
                                onShareBackup()
                            } else {
                                BackupManager.shareBackup(context).onFailure { err ->
                                    val msg = err.message ?: "Yedek paylaşılamadı."
                                    statusMessage = msg
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isWorking,
                        color = Subtle,
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Yedeği Paylaş (Drive / WhatsApp)",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(13.dp),
                            color = Ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }

                    Surface(
                        onClick = {
                            if (onImportBackup != null) {
                                onImportBackup()
                            } else {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            }
                        },
                        enabled = !isWorking,
                        color = Subtle,
                        shape = RoundedCornerShape(13.dp),
                        border = BorderStroke(1.dp, Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Yedekten Birleştir (JSON)",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(13.dp),
                            color = Ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Surface(
                    onClick = { recoveryLauncher.launch("denemelab_arsiv_kurtarma.json") },
                    enabled = !isWorking,
                    color = Subtle,
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Ham arşiv kurtarma kopyası", modifier = Modifier.fillMaxWidth().padding(13.dp),
                        color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center)
                }
                Text("Okuma hatasında bile mevcut ve son önceki deneme verisini saklar. Teknik kurtarma içindir; normal yedek olarak içe aktarılamaz.",
                    color = Muted, fontSize = 11.sp)

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        color = Ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                HorizontalDivider(color = Border)
                CloudArchiveSettings(onChanged = onCloudChanged)
                HorizontalDivider(color = Border)
                Text("Tema", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Beyaz / siyah premium tema", color = Muted, fontSize = 12.sp)
                HorizontalDivider(color = Border)
                Text("Veri ve gizlilik", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Profilin ve denemelerin cihazında tutulur. Üniversite aramaları YÖK Atlas sunucusuna iletilir.",
                    color = Muted,
                    fontSize = 12.sp
                )
                HorizontalDivider(color = Border)
                Surface(
                    onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://yokatlas.yok.gov.tr/"))
                        )
                    },
                    color = Subtle,
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Text(
                        "Resmî YÖK Atlas kaynak sitesi ↗",
                        Modifier
                            .fillMaxWidth()
                            .padding(13.dp),
                        color = Ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    "DenemeLab · ${BuildConfig.VERSION_NAME} sürümü",
                    color = Muted,
                    fontSize = 11.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (!isWorking) onDismiss() }) {
                Text("Kapat", color = Ink)
            }
        },
        containerColor = Paper
    )
}
