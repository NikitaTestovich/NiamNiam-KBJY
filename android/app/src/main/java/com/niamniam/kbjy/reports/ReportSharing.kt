package com.niamniam.kbjy.reports

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import com.niamniam.kbjy.privacy.CacheKind
import com.niamniam.kbjy.privacy.TemporaryFiles

internal const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

internal fun reportShareIntent(context: Context, report: DailyReport, english: Boolean,
                               sheets: Set<ReportSheet> = ReportSheet.entries.toSet()): Intent {
    val cache = File(context.cacheDir, "shared-reports")
    check(cache.isDirectory || cache.mkdirs()) { "Could not create report cache" }
    TemporaryFiles(context.cacheDir).clear(setOf(CacheKind.REPORTS))
    val directory = Files.createTempDirectory(cache.toPath(), "share-").toFile()
    val file = File(directory, "NiamNiam-${report.from}--${report.to}.xlsx")
    return try {
        TemporaryFiles.whileWriting(file) {
            file.outputStream().use { XlsxExporter.write(report, it, english, sheets) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = XLSX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, null)
    } catch (exception: Exception) {
        file.delete()
        directory.delete()
        throw exception
    }
}
