package com.habitrpg.common.habitica.helpers

import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import java.net.SocketTimeoutException

class ExceptionHandlerTest :
    WordSpec({
        "isExpected" should {
            "skip cancellations and network timeouts" {
                ExceptionHandler.isExpected(CancellationException("Job was cancelled")) shouldBe true
                ExceptionHandler.isExpected(SocketTimeoutException("timeout")) shouldBe true
                ExceptionHandler.isExpected(IllegalStateException("rememberCoroutineScope left the composition")) shouldBe true
            }
            "report real bugs" {
                ExceptionHandler.isExpected(IllegalStateException("boom")) shouldBe false
            }
        }
    })
