package com.example.netcellanalyzer

import android.content.Context
import android.os.Build
import android.telephony.CellInfo
import android.telephony.TelephonyManager

/**
 * Asks the phone for fresh cell details. The answer is empty when there is no mobile radio or it is
 * switched off. Throws SecurityException without permission for the precise location.
 */
@Throws(SecurityException::class)
fun TelephonyManager.readCells(context: Context, done: (List<CellInfo>) -> Unit) {
    try {
        if (Build.VERSION.SDK_INT >= 29) {
            requestCellInfoUpdate(context.mainExecutor, object : TelephonyManager.CellInfoCallback() {
                override fun onCellInfo(cells: MutableList<CellInfo>) = done(cells)
                override fun onError(code: Int, detail: Throwable?) = done(emptyList())
            })
        } else {
            done(allCellInfo.orEmpty())
        }
    } catch (e: SecurityException) {
        throw e
    } catch (e: RuntimeException) {
        done(emptyList())
    }
}

/** Without a name, the network's number still tells operators apart. */
fun TelephonyManager.operatorName(): String =
    networkOperatorName.orEmpty().ifBlank { networkOperator.orEmpty() }
