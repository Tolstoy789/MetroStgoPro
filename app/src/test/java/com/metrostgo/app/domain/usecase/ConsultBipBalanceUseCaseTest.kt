package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.BipBalance
import com.metrostgo.app.domain.model.BipBalanceResult
import com.metrostgo.app.domain.repository.BipBalanceRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsultBipBalanceUseCaseTest {

    @Test
    fun `invalid number fails without hitting the repository`() = runTest {
        var called = false
        val useCase = ConsultBipBalanceUseCase(
            BipBalanceRepository { called = true; BipBalanceResult.Failure("no debería llamarse") }
        )
        val result = useCase("12")
        assertTrue(result is BipBalanceResult.Failure)
        assertEquals(false, called)
    }

    @Test
    fun `valid number is normalized and passed to the repository`() = runTest {
        var received: String? = null
        val useCase = ConsultBipBalanceUseCase(
            BipBalanceRepository { number ->
                received = number
                BipBalanceResult.Success(BipBalance(number, 1990))
            }
        )
        val result = useCase(" 1234-5678 ")
        assertEquals("12345678", received)
        assertTrue(result is BipBalanceResult.Success)
        assertEquals(1990, (result as BipBalanceResult.Success).balance.balanceClp)
    }
}
