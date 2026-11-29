package com.example.core.ops

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.db.ToolkitDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ReportFormat(val ext: String, val mimeType: String, val label: String) {
    MARKDOWN("md", "text/markdown", "Markdown (.md)"),
    CSV("csv", "text/csv", "CSV (.csv)"),
    HTML("html", "text/html", "HTML (.html)")
}

class ReportGenerator(private val db: ToolkitDatabase) {

    private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    suspend fun generateReportContent(
        siteName: String,
        engineerName: String,
        format: ReportFormat,
        includeDiagnostics: Boolean,
        includeInventory: Boolean,
        includeAudit: Boolean
    ): String {
        val now = timeFmt.format(Date())
        val diagnostics = if (includeDiagnostics) db.diagnosticResultDao().getRecentOnce() else emptyList()
        val devices = if (includeInventory) db.managedDeviceDao().getAllOnce() else emptyList()
        val onus = if (includeInventory) db.oltOnuDao().getOnusOnce() else emptyList()
        val customers = if (includeInventory) db.customerDao().getAllOnce() else emptyList()
        val audits = if (includeAudit) db.auditLogDao().getAllOnce().take(100) else emptyList()

        return when (format) {
            ReportFormat.MARKDOWN -> buildString {
                appendLine("# IT SUPPORT & NETWORK ENGINEERING REPORT")
                appendLine("- **Site / Client:** ${siteName.ifBlank { "Unspecified Site" }}")
                appendLine("- **Engineer:** ${engineerName.ifBlank { "Field Technician" }}")
                appendLine("- **Generated:** $now")
                appendLine()
                if (includeInventory) {
                    appendLine("## 1. Infrastructure & Customer Summary")
                    appendLine("- Managed Devices: ${devices.size}")
                    appendLine("- Recorded/Polled ONUs: ${onus.size}")
                    appendLine("- Customers Monitored: ${customers.size}")
                    appendLine()
                    if (onus.isNotEmpty()) {
                        appendLine("### ONU Optical Telemetry")
                        appendLine("| SN | ODP | PON | VLAN | RX (dBm) | Status | Source |")
                        appendLine("|---|---|---|---|---|---|---|")
                        onus.forEach {
                            appendLine("| ${it.serialNumber} | ${it.odpCode} | ${it.ponInterface} | ${it.vlanId} | ${it.rxPowerDbm ?: "N/A"} | ${it.status} | ${it.sourceMode} |")
                        }
                        appendLine()
                    }
                    if (customers.isNotEmpty()) {
                        appendLine("### Customer Status")
                        appendLine("| Code | Name | Type | IP | ODP | Status |")
                        appendLine("|---|---|---|---|---|---|")
                        customers.forEach {
                            appendLine("| ${it.customerCode} | ${it.name} | ${it.siteType} | ${it.assignedIp} | ${it.odpCode} | ${it.status} |")
                        }
                        appendLine()
                    }
                }
                if (includeDiagnostics) {
                    appendLine("## 2. Diagnostic Results (${diagnostics.size})")
                    if (diagnostics.isEmpty()) {
                        appendLine("_No diagnostics recorded yet._")
                    } else {
                        diagnostics.forEach {
                            appendLine("### [${it.module}] ${it.target} (${if (it.isSuccess) "OK" else "FAIL"} - ${it.durationMs} ms)")
                            appendLine("Summary: ${it.summary}")
                            appendLine("```")
                            appendLine(it.rawOutput.take(1200))
                            appendLine("```")
                        }
                    }
                    appendLine()
                }
                if (includeAudit) {
                    appendLine("## 3. Audit Log (Latest ${audits.size})")
                    audits.forEach {
                        appendLine("- `[${timeFmt.format(Date(it.timestamp))}]` **${it.module}/${it.action}** `${it.target}` -> `${it.status}`: ${it.details}")
                    }
                }
            }

            ReportFormat.CSV -> buildString {
                appendLine("Timestamp,Category,Target,Status,Summary")
                diagnostics.forEach {
                    appendLine("\"${timeFmt.format(Date(it.timestamp))}\",\"DIAG:${it.module}\",\"${escCsv(it.target)}\",\"${if (it.isSuccess) "OK" else "FAIL"}\",\"${escCsv(it.summary)}\"")
                }
                onus.forEach {
                    appendLine("\"${timeFmt.format(Date(it.lastPolledAt))}\",\"ONU:${it.odpCode}\",\"${escCsv(it.serialNumber)}\",\"${it.status}\",\"RX=${it.rxPowerDbm ?: "N/A"} dBm VLAN=${it.vlanId} (${it.sourceMode})\"")
                }
                customers.forEach {
                    appendLine("\"${timeFmt.format(Date(it.updatedAt))}\",\"CUST:${it.siteType}\",\"${escCsv(it.customerCode)}\",\"${it.status}\",\"${escCsv(it.name)} IP=${it.assignedIp}\"")
                }
                audits.forEach {
                    appendLine("\"${timeFmt.format(Date(it.timestamp))}\",\"AUDIT:${it.module}\",\"${escCsv(it.target)}\",\"${it.status}\",\"${escCsv(it.details)}\"")
                }
            }

            ReportFormat.HTML -> buildString {
                appendLine("<!DOCTYPE html><html><head><meta charset='utf-8'><title>IT Net Toolkit Report</title>")
                appendLine("<style>body{font-family:sans-serif;margin:24px;color:#0f172a}h1{color:#007c77}table{border-collapse:collapse;width:100%;margin:12px 0}th,td{border:1px solid #cbd5e1;padding:8px;font-size:13px;text-align:left}th{background:#f1f5f9}pre{background:#0b1220;color:#e2e8f0;padding:12px;border-radius:6px;overflow-x:auto}</style></head><body>")
                appendLine("<h1>IT Support &amp; Network Engineering Report</h1>")
                appendLine("<p><strong>Site:</strong> ${escHtml(siteName.ifBlank { "Unspecified Site" })} | <strong>Engineer:</strong> ${escHtml(engineerName.ifBlank { "Field Technician" })} | <strong>Generated:</strong> $now</p>")
                if (includeInventory && onus.isNotEmpty()) {
                    appendLine("<h2>ONU Optical Telemetry</h2><table><tr><th>SN</th><th>ODP</th><th>PON</th><th>VLAN</th><th>RX (dBm)</th><th>Status</th><th>Source</th></tr>")
                    onus.forEach {
                        appendLine("<tr><td>${escHtml(it.serialNumber)}</td><td>${escHtml(it.odpCode)}</td><td>${escHtml(it.ponInterface)}</td><td>${it.vlanId}</td><td>${it.rxPowerDbm ?: "N/A"}</td><td>${escHtml(it.status)}</td><td>${escHtml(it.sourceMode)}</td></tr>")
                    }
                    appendLine("</table>")
                }
                if (includeDiagnostics) {
                    appendLine("<h2>Recent Diagnostics (${diagnostics.size})</h2>")
                    diagnostics.forEach {
                        appendLine("<h3>[${escHtml(it.module)}] ${escHtml(it.target)} - ${if (it.isSuccess) "OK" else "FAIL"} (${it.durationMs}ms)</h3>")
                        appendLine("<p>${escHtml(it.summary)}</p><pre>${escHtml(it.rawOutput.take(1200))}</pre>")
                    }
                }
                if (includeAudit) {
                    appendLine("<h2>Audit Trail (${audits.size})</h2><table><tr><th>Time</th><th>Module</th><th>Action</th><th>Target</th><th>Status</th><th>Details</th></tr>")
                    audits.forEach {
                        appendLine("<tr><td>${timeFmt.format(Date(it.timestamp))}</td><td>${escHtml(it.module)}</td><td>${escHtml(it.action)}</td><td>${escHtml(it.target)}</td><td>${escHtml(it.status)}</td><td>${escHtml(it.details)}</td></tr>")
                    }
                    appendLine("</table>")
                }
                appendLine("</body></html>")
            }
        }
    }

    fun writeTempReportFile(context: Context, content: String, format: ReportFormat): Uri {
        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(reportsDir, "noc_report_$stamp.${format.ext}")
        outFile.writeText(content)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    }

    private fun escCsv(s: String): String = s.replace("\"", "\"\"").replace("\n", " ")

    private fun escHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
