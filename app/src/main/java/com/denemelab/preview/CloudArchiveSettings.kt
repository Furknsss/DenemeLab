package com.denemelab.preview

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun CloudArchiveSettings(onChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { CloudArchiveSync.auth(context) }
    var user by remember { mutableStateOf(auth?.currentUser) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var auto by remember { mutableStateOf(CloudArchiveSync.autoEnabled(context)) }
    Text("Bulut arşivi", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DlColors.Ink)
    if (auth == null) {
        Text("Bu APK Firebase yapılandırması içermiyor. Tüm denemelerin cihazda çalışır; buluta hiçbir veri gönderilmez.",
            color = DlColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
        return
    }
    fun launchAction(action: suspend () -> String) {
        if (working) return
        working = true
        scope.launch {
            try {
                status = action()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                status = e.localizedMessage ?: "İşlem başarısız; yerel arşiv korundu."
            } finally {
                user = auth.currentUser
                password = ""
                auto = CloudArchiveSync.autoEnabled(context)
                working = false
                onChanged()
            }
        }
    }
    if (user == null) {
        Text("Denemeleri yalnızca giriş yaptıktan ve eşitlemeyi seçtikten sonra kişisel bulut arşivine aktarabilirsin.",
            color = DlColors.Muted, fontSize = 11.sp, lineHeight = 16.sp)
        OutlinedTextField(email, { email = it }, label = { Text("E-posta") },
            singleLine = true, enabled = !working, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Şifre") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            enabled = !working, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(enabled = !working && email.isNotBlank() && password.isNotBlank(),
                onClick = { launchAction { CloudArchiveSync.signIn(context, email, password); "Giriş yapıldı." } }) { Text("Giriş yap") }
            TextButton(enabled = !working && email.isNotBlank() && password.length >= 6,
                onClick = { launchAction { CloudArchiveSync.register(context, email, password); "Doğrulama e-postası gönderildi." } }) { Text("Hesap oluştur") }
        }
    } else {
        Text(user?.email.orEmpty(), color = DlColors.Ink, fontSize = 12.sp)
        if (user?.isEmailVerified != true) {
            TextButton(enabled = !working, onClick = {
                launchAction { CloudArchiveSync.resendVerification(context); "Doğrulama e-postası gönderildi." }
            }) { Text("Doğrulama e-postası gönder") }
        }
        Text("Eşitleme mevcut deneme kayıtlarını bu hesaba aktarabilir. Çakışan kayıtlar otomatik ezilmez.",
            fontSize = 11.sp, color = DlColors.Muted, lineHeight = 16.sp)
        Button(enabled = !working, onClick = {
            launchAction { val result = CloudArchiveSync.sync(context); "${result.count} deneme eşitlendi." }
        }, modifier = Modifier.fillMaxWidth()) { Text("Deneme arşivini eşitle") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Açılışta ve kayıt değişince eşitle", fontSize = 12.sp, color = DlColors.Ink)
                Text("İlk başarılı manuel eşitleme gerekir.", fontSize = 10.sp, color = DlColors.Muted)
            }
            Switch(checked = auto, enabled = !working, onCheckedChange = {
                if (CloudArchiveSync.setAutoEnabled(context, it)) {
                    auto = it
                    onChanged()
                } else status = "Önce doğrulanmış hesabınla başarılı bir manuel eşitleme yap."
            })
        }
        TextButton(enabled = !working, onClick = {
            CloudArchiveSync.setAutoEnabled(context, false)
            auth.signOut()
            user = null
            auto = false
            status = "Çıkış yapıldı; yerel denemeler korundu."
            onChanged()
        }) { Text("Çıkış yap") }
    }
    if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (status.isNotBlank()) Text(status, color = DlColors.Ink, fontSize = 11.sp, lineHeight = 16.sp)
}
