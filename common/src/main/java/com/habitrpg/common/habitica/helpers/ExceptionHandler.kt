package com.habitrpg.common.habitica.helpers

import android.util.Log
import com.habitrpg.common.habitica.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

class ExceptionHandler {
    private var exceptionLogger: ((Throwable) -> Unit)? = null

    companion object {
        private var instance = ExceptionHandler()

        fun init(exceptionLogger: ((Throwable) -> Unit)? = null) {
            instance.exceptionLogger = exceptionLogger
        }

        fun coroutine(handler: ((Throwable) -> Unit)? = null): CoroutineExceptionHandler =
            CoroutineExceptionHandler { _, throwable ->
                reportError(throwable)
                handler?.invoke(throwable)
            }

        fun reportError(throwable: Throwable) {
            if (BuildConfig.DEBUG) {
                try {
                    Log.e("ObservableError", Log.getStackTraceString(throwable))
                } catch (ignored: Exception) {
                }
            } else {
                Log.e("ObservableError", Log.getStackTraceString(throwable))
                if (!isExpected(throwable)) {
                    instance.exceptionLogger?.invoke(throwable)
                }
            }
        }

        // Cancellations and flaky connections are normal operation, not bugs worth a crash report
        fun isExpected(throwable: Throwable): Boolean =
            throwable is CancellationException ||
                throwable is UnknownHostException ||
                throwable is SocketException ||
                throwable is SocketTimeoutException ||
                throwable.message?.endsWith(" was cancelled") == true ||
                throwable.message == "rememberCoroutineScope left the composition"
    }
}

fun CoroutineScope.launchCatching(
    errorHandler: ((Throwable) -> Unit)? = null,
    context: CoroutineContext = EmptyCoroutineContext,
    function: suspend CoroutineScope.() -> Unit,
): Job =
    launch(
        ExceptionHandler.coroutine {
            errorHandler?.invoke(it)
        } + context,
        block = function,
    )
