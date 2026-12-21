package com.habitrpg.wearos.habitica.data.repositories

import com.habitrpg.wearos.habitica.data.ApiClient
import com.habitrpg.wearos.habitica.models.NetworkResult
import com.habitrpg.wearos.habitica.models.user.User
import io.kotest.core.spec.style.WordSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk

class UserRepositoryTest :
    WordSpec({
        lateinit var apiClient: ApiClient
        lateinit var repository: UserRepository

        fun user(id: String) = User().apply { this.id = id }

        beforeEach {
            apiClient = mockk()
            repository = UserRepository(apiClient, UserLocalRepository())
        }

        "retrieveUser" should {
            "save the loaded user" {
                val user = user("user-1")
                coEvery { apiClient.getUser() } returns NetworkResult.Success(user, true)
                repository.retrieveUser(true) shouldBe user
                repository.getUser().value shouldBe user
                coVerify(exactly = 0) { apiClient.getUser(true) }
            }

            "load again if a fresh user is needed but the response was cached" {
                val freshUser = user("fresh")
                coEvery { apiClient.getUser() } returns NetworkResult.Success(user("cached"), false)
                coEvery { apiClient.getUser(true) } returns NetworkResult.Success(freshUser, true)
                repository.retrieveUser(true) shouldBe freshUser
                repository.getUser().value shouldBe freshUser
            }

            "keep the saved user on errors" {
                val user = user("user-1")
                coEvery { apiClient.getUser() } returnsMany
                    listOf(NetworkResult.Success(user, true), NetworkResult.Error(Exception(), true))
                repository.retrieveUser()
                repository.retrieveUser() shouldBe null
                repository.getUser().value shouldBe user
            }
        }

        "updateUser" should {
            "save the returned user" {
                val user = user("user-1")
                coEvery { apiClient.updateUser(mapOf("preferences.sleep" to true)) } returns NetworkResult.Success(user, true)
                repository.updateUser(mapOf("preferences.sleep" to true)) shouldBe user
                repository.getUser().value shouldBe user
            }
        }

        "clearData" should {
            "forget the user" {
                coEvery { apiClient.getUser() } returns NetworkResult.Success(user("user-1"), true)
                repository.retrieveUser()
                repository.clearData()
                repository.getUser().value shouldBe null
            }
        }

        "authentication" should {
            "come from the api client" {
                every { apiClient.userID } returns "user-1"
                every { apiClient.hasAuthentication() } returns true
                repository.userID shouldBe "user-1"
                repository.hasAuthentication shouldBe true
            }
        }
    })
