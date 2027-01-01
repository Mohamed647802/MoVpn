package com.movpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.SplitTunnelMode
import com.movpn.app.ui.InstalledAppItem
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppBorder
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppSecondary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppTextPrimary
import com.movpn.app.ui.theme.AppTextSecondary

@Composable
fun SplitTunnelScreen(
    isArabic: Boolean,
    mode: SplitTunnelMode,
    selectedPackages: List<String>,
    apps: List<InstalledAppItem>,
    onLoadApps: () -> Unit,
    onSetMode: (SplitTunnelMode) -> Unit,
    onToggleApp: (String) -> Unit,
    onBack: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onLoadApps() }

    val filtered = remember(apps, query, showSystemApps) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            (showSystemApps || !app.isSystem) &&
                (q.isBlank() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = AppSurface, border = BorderStroke(1.dp, AppBorder)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = AppTextPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isArabic) "تقسيم النفق للتطبيقات (Split Tunneling)" else "App Split Tunneling", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isArabic) "وفّر باقة المضيف بتمرير التطبيقات المهمة فقط عبر الكويت" else "Route only needed apps through Kuwait to save host bandwidth",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppSecondary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == SplitTunnelMode.DISABLED,
                        onClick = { onSetMode(SplitTunnelMode.DISABLED) },
                        label = { Text(if (isArabic) "كل التطبيقات" else "All Apps", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                    )
                    FilterChip(
                        selected = mode == SplitTunnelMode.INCLUDE_ONLY_SELECTED,
                        onClick = { onSetMode(SplitTunnelMode.INCLUDE_ONLY_SELECTED) },
                        label = { Text(if (isArabic) "المحدد فقط" else "Only Selected", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                    )
                    FilterChip(
                        selected = mode == SplitTunnelMode.EXCLUDE_SELECTED,
                        onClick = { onSetMode(SplitTunnelMode.EXCLUDE_SELECTED) },
                        label = { Text(if (isArabic) "استثناء المحدد" else "Bypass Selected", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppSecondary.copy(alpha = 0.22f), selectedLabelColor = AppSecondary)
                    )
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(if (isArabic) "ابحث باسم التطبيق..." else "Search apps...", fontSize = 12.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = AppTextSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AppPrimary, unfocusedBorderColor = AppBorder),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val checked = selectedPackages.contains(app.packageName)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppSurface,
                    border = BorderStroke(1.dp, if (checked) AppPrimary.copy(alpha = 0.6f) else AppBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleApp(app.packageName) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, color = AppTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, color = AppTextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggleApp(app.packageName) },
                            colors = CheckboxDefaults.colors(checkedColor = AppPrimary)
                        )
                    }
                }
            }
        }
    }
}
