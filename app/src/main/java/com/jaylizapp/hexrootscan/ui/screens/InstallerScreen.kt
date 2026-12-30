package com.jaylizapp.hexrootscan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jaylizapp.hexrootscan.logic.ScannerViewModel
import com.jaylizapp.hexrootscan.ui.components.rememberTermuxCommandRunner
import com.jaylizapp.hexrootscan.ui.theme.HexAccent
import com.jaylizapp.hexrootscan.ui.theme.HexPanel
import com.jaylizapp.hexrootscan.ui.theme.HexText

@Composable
fun InstallerScreen(viewModel: ScannerViewModel) {
    val isDarkMode = viewModel.isDarkMode
    val currentAccent = viewModel.currentAccentColor
    val currentPanel = if (isDarkMode) HexPanel else Color.White
    val currentText = if (isDarkMode) HexText else Color(0xFF333333)
    val runTermuxCommand = rememberTermuxCommandRunner(viewModel)
    val context = LocalContext.current
    val home = "/data/data/com.termux/files/home"

    val sections = listOf(
        "TERMUX BASE PACKAGES" to listOf(
            "Install runtimes and network tools" to
                "pkg update -y && pkg install -y git perl ruby python nmap dnsutils whois curl clang make perl-net-ssleay"
        ),
        "NIKTO" to listOf(
            "Install or update Nikto" to
                "if [ -d $home/nikto/.git ]; then git -C $home/nikto pull --ff-only; else git clone --depth 1 https://github.com/sullo/nikto.git $home/nikto; fi && perl $home/nikto/program/nikto.pl -Version"
        ),
        "WHATWEB" to listOf(
            "Install or update WhatWeb and Ruby gems" to
                "if [ -d $home/WhatWeb/.git ]; then git -C $home/WhatWeb pull --ff-only; else git clone --depth 1 https://github.com/urbanadventurer/WhatWeb.git $home/WhatWeb; fi && cd $home/WhatWeb && gem install bundler && bundle install && bundle exec ./whatweb --version"
        ),
        "DNSENUM" to listOf(
            "Install DNSenum Perl modules" to
                "pkg install -y perl-net-ip perl-net-dns perl-net-netmask perl-xml-writer perl-string-random || (pkg install -y make clang && PERL_MM_USE_DEFAULT=1 cpan -T Net::IP Net::DNS Net::Netmask XML::Writer String::Random)",
            "Install or update DNSenum" to
                "if [ -d $home/dnsenum/.git ]; then git -C $home/dnsenum pull --ff-only; else git clone --depth 1 https://github.com/fwaeytens/dnsenum.git $home/dnsenum; fi && perl $home/dnsenum/dnsenum.pl --help >/dev/null && echo 'DNSenum ready'"
        )
    )

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Text("TOOL INSTALLATION & REPAIR CENTER", color = currentAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = currentPanel),
            border = BorderStroke(1.dp, currentAccent.copy(alpha = 0.35f)),
            shape = RoundedCornerShape(10.dp)
        ) {
            Column(Modifier.padding(10.dp)) {
                Text("ONE-TIME TERMUX SETUP", color = currentAccent, fontSize = 11.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open Termux once and run this command there. Then tap any RUN button and grant HexRootScan's Termux permission when Android asks.",
                    color = currentText,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(4.dp))
                SelectionContainer {
                    Text(
                        "mkdir -p ~/.termux && (grep -q '^allow-external-apps=' ~/.termux/termux.properties 2>/dev/null && sed -i 's/^allow-external-apps=.*/allow-external-apps=true/' ~/.termux/termux.properties || echo 'allow-external-apps=true' >> ~/.termux/termux.properties) && termux-reload-settings",
                        color = if (isDarkMode) Color(0xFFD6E1FF) else Color(0xFF244BB5),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        val intent = context.packageManager.getLaunchIntentForPackage("com.termux")
                        if (intent != null) context.startActivity(intent)
                        else viewModel.reportTermuxSetupRequired("Termux is not installed.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = currentAccent),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("OPEN TERMUX", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            sections.forEach { (sectionTitle, tools) ->
                item {
                    Text(sectionTitle, color = currentAccent.copy(alpha = 0.85f), fontSize = 11.sp,
                        fontWeight = FontWeight.Black, modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp))
                }
                items(tools) { (name, cmd) ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = currentPanel),
                        border = BorderStroke(1.dp, currentAccent.copy(0.2f))
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, color = currentText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(cmd, color = currentText.copy(alpha = 0.8f), fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace, maxLines = 2)
                            }
                            Button(
                                onClick = { runTermuxCommand(cmd) },
                                colors = ButtonDefaults.buttonColors(containerColor = currentAccent),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                                Spacer(Modifier.width(6.dp))
                                Text("RUN", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }
    }
}
