package com.mosaabai.fleetcommander.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.core.BackupFormatException
import com.mosaabai.fleetcommander.core.FleetAppState
import com.mosaabai.fleetcommander.core.ConversationBackupCrypto
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

@Composable
fun ConversationBackupPanel(
    repository: LocalConversationRepository,
    state: FleetAppState,
    enabled: Boolean,
    onBusyChanged: (Boolean) -> Unit,
    onStatus: (String) -> Unit,
    onRestored: (FleetAppState) -> Unit,
    onDeleteLocalData: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        if (uri == null) {
            passphrase = ""
            confirmation = ""
            return@rememberLauncherForActivityResult
        }
        val secret = passphrase.toCharArray()
        scope.launch {
            working = true
            onBusyChanged(true)
            try {
                val archive = withContext(Dispatchers.IO) {
                    repository.createBackup(state, secret)
                }
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "w")
                            ?: throw IOException("Unable to open selected backup destination")
                        output.use { it.write(archive) }
                    }
                    onStatus("تم إنشاء نسخة احتياطية مشفرة للمحادثة والشيفتات ونتائج الرحلات. احتفظ بكلمة المرور في مكان آمن.")
                } finally {
                    archive.fill(0)
                }
            } catch (_: BackupFormatException) {
                onStatus("تعذر إنشاء النسخة. تحقق من كلمة المرور وحاول مرة أخرى.")
            } catch (_: Exception) {
                onStatus("تعذر إنشاء الملف. لم يتم تغيير البيانات المحلية.")
            } finally {
                secret.fill('\u0000')
                passphrase = ""
                confirmation = ""
                working = false
                onBusyChanged(false)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            passphrase = ""
            confirmation = ""
            return@rememberLauncherForActivityResult
        }
        val secret = passphrase.toCharArray()
        scope.launch {
            working = true
            onBusyChanged(true)
            try {
                val archive = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { readBounded(it) }
                        ?: throw IOException("Unable to read selected backup")
                }
                val restored = try {
                    withContext(Dispatchers.IO) {
                        repository.restoreAppBackup(archive, secret)
                    }
                } finally {
                    archive.fill(0)
                }
                onRestored(restored)
                onStatus("تم استيراد النسخة ودمج المحادثات والشيفتات ونتائج الرحلات دون حذف السجل المحلي.")
            } catch (_: BackupFormatException) {
                onStatus("كلمة المرور غير صحيحة أو ملف النسخة تالف. لم تتغير بياناتك.")
            } catch (_: Exception) {
                onStatus("تعذر استيراد النسخة. لم يتم استبدال البيانات المحلية.")
            } finally {
                secret.fill('\u0000')
                passphrase = ""
                confirmation = ""
                working = false
                onBusyChanged(false)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = {
                expanded = !expanded
                if (!expanded) {
                    passphrase = ""
                    confirmation = ""
                }
            },
            enabled = enabled && !working,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (expanded) "إخفاء الذاكرة والنسخ الاحتياطي" else "الذاكرة المحلية والنسخ الاحتياطي")
        }
        if (expanded) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF10212D)),
            ) {
                Column(
                    modifier = Modifier.padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("المحادثة والشيفتات ونتائج الرحلات اليدوية محفوظة محليًا داخل التطبيق ومشفّرة بمفتاح Android Keystore.", color = Color(0xFFEAF4F7), fontSize = 11.sp)
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it.take(ConversationBackupCrypto.MAX_PASSPHRASE_LENGTH) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("كلمة مرور النسخة (12 حرفًا على الأقل)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = enabled && !working,
                    )
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it.take(ConversationBackupCrypto.MAX_PASSPHRASE_LENGTH) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("تأكيد كلمة المرور للتصدير") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = enabled && !working,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { exportLauncher.launch("fleet-commander-backup.fcbak") },
                            enabled = enabled && !working &&
                                passphrase.length >= ConversationBackupCrypto.MIN_PASSPHRASE_LENGTH &&
                                passphrase == confirmation && (state.messages.isNotEmpty() || state.shiftSessions.isNotEmpty() || state.rideOutcomes.isNotEmpty()),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("تصدير مشفّر", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { importLauncher.launch(arrayOf("*/*")) },
                            enabled = enabled && !working &&
                                passphrase.length >= ConversationBackupCrypto.MIN_PASSPHRASE_LENGTH,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("استيراد ودمج", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "النسخة قابلة للنقل ومشفرة بكلمة مرور تختارها. لا نحفظ كلمة المرور ولا نستخدم مزامنة أو تخزينًا سحابيًا. فقدان كلمة المرور يمنع استعادة الملف.",
                        color = Color(0xFF9CB0BC),
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                    )
                    TextButton(
                        onClick = { confirmDelete = true },
                        enabled = enabled && !working && (state.messages.isNotEmpty() || state.shiftSessions.isNotEmpty() || state.rideOutcomes.isNotEmpty()),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("حذف كل البيانات المحلية من هذا الهاتف", color = Color(0xFFFF9A9A), fontSize = 11.sp)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف كل البيانات المحلية؟") },
            text = {
                Text(
                    "سيُحذف سجل المحادثة والشيفتات ونتائج الرحلات المشفر ومفتاحها من هذا الهاتف. ملفات النسخ الاحتياطية التي صدّرتها خارج التطبيق لن تُحذف، ويمكنك حذفها يدويًا من مدير الملفات.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        passphrase = ""
                        confirmation = ""
                        onDeleteLocalData()
                    },
                ) {
                    Text("حذف نهائي", color = Color(0xFFFF9A9A))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("إلغاء")
                }
            },
        )
    }
}

private fun readBounded(input: InputStream): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) continue
        if (output.size() + count > ConversationBackupCrypto.MAX_BACKUP_BYTES) {
            throw IOException("Backup file exceeds the size limit")
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
