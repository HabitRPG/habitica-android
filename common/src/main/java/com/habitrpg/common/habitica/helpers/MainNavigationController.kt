package com.habitrpg.common.habitica.helpers

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.navigation.ActivityNavigator
import androidx.navigation.NavController
import androidx.navigation.NavDeepLinkRequest
import androidx.navigation.NavDirections
import androidx.navigation.navOptions
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import java.util.Date
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

object MainNavigationController : Navigator {
    var lastNavigation: Date? = null

    private val scope = MainScope()

    private var controllerReference: WeakReference<NavController>? = null

    private val navController: NavController?
        get() {
            return controllerReference?.get()
        }

    val isReady: Boolean
        get() = controllerReference?.get() != null

    val rootDestinationId: Int
        get() = navController?.graph?.startDestinationId ?: 0

    // Every back stack entry is saved into the activity state; too many overflow the binder limit (TransactionTooLargeException).
    private const val MAX_BACK_STACK_SIZE = 20

    private fun trimBackStack() {
        if ((navController?.currentBackStack?.value?.size ?: 0) > MAX_BACK_STACK_SIZE) {
            navController?.popBackStack(destinationId = rootDestinationId, false)
        }
    }

    fun setup(navController: NavController) {
        controllerReference = WeakReference(navController)
    }

    fun updateLabel(
        destinationID: Int,
        label: String,
    ) {
        navController?.findDestination(destinationID)?.label = label
    }

    override fun navigate(
        transactionId: Int,
        args: Bundle?,
    ) = navigate(transactionId, args, false)

    /**
     * For drawer entries: pops back to the root screen and reuses the destination if it is already on top,
     * so switching between top-level screens doesn't grow the back stack.
     */
    fun navigateTopLevel(
        transactionId: Int,
        args: Bundle? = null,
    ) = navigate(transactionId, args, true)

    private fun navigate(
        transactionId: Int,
        args: Bundle?,
        topLevel: Boolean,
    ) {
        if (abs((lastNavigation?.time ?: 0) - Date().time) > 500) {
            lastNavigation = Date()
            try {
                // Activities open on top of the current screen, so leave the back stack alone for them
                val isFragmentDestination = navController?.graph?.findNode(transactionId) !is ActivityNavigator.Destination
                if ((topLevel && isFragmentDestination) || transactionId == rootDestinationId) {
                    navController?.navigate(
                        transactionId,
                        args,
                        navOptions {
                            popUpTo(rootDestinationId) { inclusive = false }
                            launchSingleTop = true
                        },
                    )
                    return
                }
                trimBackStack()
                navController?.navigate(transactionId, args)
            } catch (e: IllegalArgumentException) {
                Log.e("Main Navigation", e.localizedMessage ?: "")
            } catch (error: Exception) {
                Log.e("Main Navigation", error.localizedMessage ?: "")
            }
        }
    }

    fun navigateWhenResumed(
        transactionId: Int,
        args: Bundle?,
    ) {
        scope.launch {
            val isResumed =
                withTimeoutOrNull(5.seconds) {
                    while (!isHostResumed) {
                        delay(50.milliseconds)
                    }
                }
            if (isResumed != null) {
                navigate(transactionId, args)
            }
        }
    }

    private val isHostResumed: Boolean
        get() =
            navController
                ?.currentBackStackEntry
                ?.lifecycle
                ?.currentState
                ?.isAtLeast(Lifecycle.State.RESUMED) == true

    fun navigateWhenResumed(directions: NavDirections) {
        navigateWhenResumed(directions.actionId, directions.arguments)
    }

    override fun navigate(directions: NavDirections) {
        if (abs((lastNavigation?.time ?: 0) - Date().time) > 500) {
            lastNavigation = Date()
            try {
                navController?.navigate(directions)
                trimBackStack()
            } catch (e: IllegalArgumentException) {
                Log.e("Main Navigation", e.localizedMessage ?: "")
            }
        }
    }

    override fun navigate(uriString: String) {
        val uri = uriString.toUri()
        var builder = uri.buildUpon()
        if (uri.scheme == null) {
            builder = builder.scheme("https")
        }
        if (uri.host == null) {
            builder = builder.authority("habitica.com")
        }
        navigate(builder.build())
    }

    override fun navigate(uri: Uri) {
        if (navController?.graph?.hasDeepLink(uri) == true) {
            trimBackStack()
            navController?.navigate(uri)
        } else {
            val intent = Intent(Intent.ACTION_VIEW, uri)
            try {
                navController?.context?.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    override fun navigate(request: NavDeepLinkRequest) {
        if (navController?.graph?.hasDeepLink(request) == true) {
            trimBackStack()
            navController?.navigate(request)
        }
    }

    override fun handle(deeplink: Intent) {
        navController?.handleDeepLink(deeplink)
    }

    override fun navigateBack() {
        navController?.navigateUp()
    }
}
