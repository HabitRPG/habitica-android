package com.habitrpg.wearos.habitica.util

import android.util.Log
import androidx.lifecycle.MutableLiveData
import com.habitrpg.android.habitica.R
import com.habitrpg.wearos.habitica.managers.AppStateManager
import com.habitrpg.wearos.habitica.models.DisplayedError
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlin.coroutines.EmptyCoroutineContext

class ExceptionHandlerBuilderTest :
    WordSpec({
        val appStateManager = AppStateManager()
        val builder = ExceptionHandlerBuilder(appStateManager)

        beforeSpec {
            mockkStatic(Log::class)
            every { Log.e(any(), any(), any()) } returns 0
        }
        afterSpec { unmockkStatic(Log::class) }

        fun displayedError(throwable: Throwable): DisplayedError? {
            val presenter =
                object : ErrorPresenter {
                    override val errorValues = MutableLiveData<DisplayedError>()
                }
            appStateManager.startLoading()
            var handled: Throwable? = null
            builder.userFacing(presenter) { handled = it }.handleException(EmptyCoroutineContext, throwable)
            handled shouldBe throwable
            appStateManager.isLoading.value shouldBe false
            return presenter.errorValues.value
        }

        "userFacing" should {
            "show connection problems as disconnected" {
                displayedError(IOException("timeout"))?.let { it.icon to it.title } shouldBe (R.drawable.disconnected to "Disconnected")
            }

            "explain failed google logins" {
                displayedError(Exception("12501: "))?.title shouldBe "There was an error when signing in with Google."
            }

            "show the message of other errors" {
                displayedError(Exception("Not enough mana"))?.title shouldBe "Not enough mana"
                displayedError(Exception()) shouldBe null
            }
        }

        "silent" should {
            "only call the handler" {
                var handled: Throwable? = null
                val exception = Exception("silent")
                builder.silent { handled = it }.handleException(EmptyCoroutineContext, exception)
                handled shouldBe exception
            }
        }
    })
