package com.habitrpg.android.habitica.ui.fragments.support

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.widget.Toast
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.FAQRepository
import com.habitrpg.android.habitica.databinding.FragmentSupportMainBinding
import com.habitrpg.android.habitica.extensions.openBrowserLink
import com.habitrpg.android.habitica.helpers.AppConfigManager
import com.habitrpg.android.habitica.helpers.ClientConfigKey
import com.habitrpg.android.habitica.ui.fragments.BaseMainFragment
import com.habitrpg.android.habitica.ui.views.HabiticaSnackbar
import com.habitrpg.common.habitica.extensions.DataBindingUtils
import com.habitrpg.common.habitica.helpers.AppTestingLevel
import com.habitrpg.common.habitica.helpers.MainNavigationController
import com.habitrpg.common.habitica.helpers.launchCatching
import com.plattysoft.leonids.ParticleSystem
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SupportMainFragment : BaseMainFragment<FragmentSupportMainBinding>() {
    override var binding: FragmentSupportMainBinding? = null

    override fun createBinding(
        inflater: LayoutInflater,
        container: ViewGroup?,
    ): FragmentSupportMainBinding = FragmentSupportMainBinding.inflate(inflater, container, false)

    @Inject
    lateinit var faqRepository: FAQRepository

    @Inject
    lateinit var appConfigManager: AppConfigManager

    private val privacyPolicyLink = "https://habitica.com/static/privacy"
    private val termsLink = "https://habitica.com/static/terms"
    private val hallOfContributorsLink = "https://habitica.com/hall/contributors"
    private val hallOfPatronsLink = "https://habitica.com/hall/patrons"
    private val androidSourceCodeLink = "https://github.com/HabitRPG/habitrpg-android/"
    private val blueskyLink = "https://bsky.app/profile/habitica.com"
    private val googlePlayLink = "https://play.google.com/store/apps/details?id=com.habitrpg.android.habitica"

    private var versionNumberTappedCount = 0

    private val versionName: String by lazy {
        try {
            @Suppress("DEPRECATION")
            mainActivity
                ?.packageManager
                ?.getPackageInfo(
                    mainActivity?.packageName ?: "",
                    0,
                )?.versionName ?: ""
        } catch (e: PackageManager.NameNotFoundException) {
            ""
        }
    }

    private val versionCode: Int by lazy {
        try {
            @Suppress("DEPRECATION")
            mainActivity
                ?.packageManager
                ?.getPackageInfo(
                    mainActivity?.packageName ?: "",
                    0,
                )?.versionCode ?: 0
        } catch (e: PackageManager.NameNotFoundException) {
            0
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        hidesToolbar = true
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding?.usingHabiticaWrapper?.setOnClickListener {
            MainNavigationController.navigate(R.id.FAQOverviewFragment)
        }
        binding?.bugsFixesWrapper?.setOnClickListener {
            MainNavigationController.navigate(R.id.bugFixFragment)
        }
        binding?.suggestionsFeedbackWrapper?.setOnClickListener {
            val feedbackURL = appConfigManager.value(ClientConfigKey.feedbackURL)
            if (feedbackURL.isNotBlank()) openBrowserLink(feedbackURL)
        }

        binding?.resetTutorialButton?.setOnClickListener {
            lifecycleScope.launchCatching {
                userRepository.resetTutorial()
                mainActivity?.showSnackbar(
                    null,
                    null,
                    getString(R.string.tutorial_reset_confirmation),
                    displayType = HabiticaSnackbar.SnackbarDisplayType.SUCCESS,
                )
            }
        }
        binding?.websiteButton?.setOnClickListener { openWebsite() }
        binding?.googlePlayStoreButton?.setOnClickListener { openGooglePlay() }
        binding?.hallOfContributorsButton?.setOnClickListener { openWebsite(hallOfContributorsLink) }
        binding?.hallOfPatronsButton?.setOnClickListener { openWebsite(hallOfPatronsLink) }
        binding?.guidelinesButton?.setOnClickListener { MainNavigationController.navigate(R.id.guidelinesActivity) }

        var versionText = getString(R.string.version_info, versionName, versionCode)
        if (appConfigManager.testingLevel() != AppTestingLevel.PRODUCTION) {
            versionText += " " + appConfigManager.testingLevel().name.lowercase()
        }
        binding?.versionInfo?.text = versionText
        binding?.versionInfo?.setOnClickListener { onVersionNumberTapped() }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            appConfigManager.valueFlow(ClientConfigKey.lastVersionCode).collect { lastVersionCode ->
                if (lastVersionCode > versionCode) {
                    binding?.updateAvailableWrapper?.visibility = View.VISIBLE
                    binding?.updateAvailableTextview?.text =
                        getString(
                            R.string.update_available,
                            appConfigManager.value(ClientConfigKey.lastVersionNumber),
                            lastVersionCode,
                        )
                } else {
                    binding?.updateAvailableWrapper?.visibility = View.GONE
                }
            }
        }
        binding?.updateAvailableWrapper?.setOnClickListener { openGooglePlay() }

        binding?.sourceCodeLink?.setOnClickListener { openBrowserLink(androidSourceCodeLink) }
        binding?.sourceCodeButton?.setOnClickListener { openBrowserLink(androidSourceCodeLink) }
        binding?.blueskyButton?.setOnClickListener { openBrowserLink(blueskyLink) }
        binding?.instagramButton?.setOnClickListener {
            openBrowserLink("https://instagram.com/${appConfigManager.value(ClientConfigKey.instagramUsername)}")
        }
        binding?.privacyPolicyButton?.setOnClickListener { openWebsite(privacyPolicyLink) }
        binding?.termsButton?.setOnClickListener { openWebsite(termsLink) }
    }

    private fun openGooglePlay() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=com.habitrpg.android.habitica".toUri()))
        } catch (_: ActivityNotFoundException) {
            openBrowserLink(googlePlayLink)
        }
    }

    private fun openWebsite(url: String = getString(R.string.base_url)) {
        val context = context ?: return
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
        val browserIntent = Intent(Intent.ACTION_VIEW, "https://".toUri())
        val defaultBrowser =
            context.packageManager
                .resolveActivity(browserIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
        val browsers =
            context.packageManager
                .queryIntentActivities(browserIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { it.activityInfo.packageName }
                .filter { it != context.packageName }
        intent.setPackage(browsers.firstOrNull { it == defaultBrowser } ?: browsers.firstOrNull())
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openBrowserLink(url)
        }
    }

    private fun onVersionNumberTapped() {
        versionNumberTappedCount += 1
        when (versionNumberTappedCount) {
            1 -> {
                context?.let { context ->
                    Toast.makeText(context, "Oh! You tapped me!", Toast.LENGTH_SHORT).show()
                }
            }

            in 5..7 -> {
                context?.let { context ->
                    Toast
                        .makeText(
                            context,
                            "Only ${8 - versionNumberTappedCount} taps left!",
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            }

            8 -> {
                context?.let { context ->
                    Toast
                        .makeText(context, "You were blessed with cats!", Toast.LENGTH_SHORT)
                        .show()
                }
                doTheThing()
            }
        }
    }

    private fun doTheThing() {
        val context = context ?: return
        listOf("Pet-Sabretooth-Base", "Pet-Sabretooth-Golden", "Pet-Sabretooth-Red").forEach { imageName ->
            DataBindingUtils.loadImage(context, imageName) { bitmap ->
                mainActivity?.runOnUiThread {
                    val anchor = binding?.anchor ?: return@runOnUiThread
                    mainActivity?.let {
                        ParticleSystem(it, 50, bitmap, 3000)
                            .setAcceleration(0.00013f, 90)
                            .setSpeedByComponentsRange(-0.08f, 0.08f, 0.05f, 0.1f)
                            .setFadeOut(200, AccelerateInterpolator())
                            .setRotationSpeed(100f)
                            .emitWithGravity(anchor, Gravity.BOTTOM, 20, 10000)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        faqRepository.close()
        super.onDestroy()
    }
}
