package com.example.hexrootscan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hexrootscan.logic.ScannerViewModel
import com.example.hexrootscan.logic.Screen
import com.example.hexrootscan.ui.components.HexInput
import com.example.hexrootscan.ui.components.StatusLed
import com.example.hexrootscan.ui.components.rememberTermuxCommandRunner
import com.example.hexrootscan.ui.theme.HexAccent
import com.example.hexrootscan.ui.theme.HexPanel
import com.example.hexrootscan.ui.theme.HexText

@Composable
fun DnsenumScreen(viewModel: ScannerViewModel) {
    val isDarkMode = viewModel.isDarkMode
    val currentAccent = viewModel.currentAccentColor
    val currentPanel = if (isDarkMode) HexPanel else Color.White
    val currentText = if (isDarkMode) HexText else Color(0xFF333333)
    val runTermuxCommand = rememberTermuxCommandRunner(viewModel)
    val domain = viewModel.target.trim()
    val quotedDomain = viewModel.shellQuote(domain)

    val options = listOf(
        "A record" to "dig +time=3 +tries=1 +noall +answer $quotedDomain A",
        "AAAA record" to "dig +time=3 +tries=1 +noall +answer $quotedDomain AAAA",
        "MX records" to "dig +time=3 +tries=1 +noall +answer $quotedDomain MX",
        "Name servers" to "dig +time=3 +tries=1 +noall +answer $quotedDomain NS",
        "TXT and SPF records" to "dig +short TXT $quotedDomain",
        "DNSenum subdomain enumeration and zone transfer checks" to "perl /data/data/com.termux/files/home/dnsenum/dnsenum.pl --enum --noreverse $quotedDomain",
        "DKIM common selectors" to listOf("default", "selector1", "selector2", "google").joinToString(" ; ") { selector ->
            "dig +short TXT ${viewModel.shellQuote("$selector._domainkey.$domain")}"
        },
        "DMARC record" to "dig +short TXT ${viewModel.shellQuote("_dmarc.$domain")}",
        "CAA records" to "dig +short CAA $quotedDomain",
        "DNSSEC DS records" to "dig +dnssec +noall +answer $quotedDomain DS",
        "Reverse DNS lookup (IP)" to "dig +time=3 +tries=1 -x $quotedDomain"
    )

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("DNS ENUMERATION MODULE", color = currentAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            StatusLed(viewModel.status)
        }
        Spacer(Modifier.height(8.dp))
        HexInput(viewModel.target, { viewModel.target = it }, "DOMAIN TARGET", Icons.Default.Language, currentAccent, isDarkMode = isDarkMode)
        Spacer(Modifier.height(12.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(options) { (label, command) ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                        if (domain.isNotEmpty()) {
                            runTermuxCommand(command)
                            viewModel.currentScreen = Screen.SCANNER
                        } else viewModel.reportTermuxSetupRequired("NO TARGET SPECIFIED")
                    },
                    colors = CardDefaults.cardColors(containerColor = currentPanel),
                    border = BorderStroke(1.dp, currentAccent.copy(0.2f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Dns, contentDescription = null, tint = currentAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(label, color = currentText, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
