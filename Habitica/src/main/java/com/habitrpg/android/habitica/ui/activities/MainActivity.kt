package com.habitrpg.android.habitica.ui.activities

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.os.LocaleListCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavDestination
import androidx.navigation.findNavController
import androidx.navigation.fragment.NavHostFragment
import androidx.preference.PreferenceManager
import com.google.android.gms.wearable.Wearable
import com.habitrpg.android.habitica.BuildConfig
import com.habitrpg.android.habitica.MainNavDirections
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.ApiClient
import com.habitrpg.android.habitica.data.InventoryRepository
import com.habitrpg.android.habitica.data.TaskRepository
import com.habitrpg.android.habitica.databinding.ActivityMainBinding
import com.habitrpg.android.habitica.extensions.hideKeyboard
import com.habitrpg.android.habitica.helpers.AppConfigManager
import com.habitrpg.android.habitica.helpers.CrashReporter
import com.habitrpg.android.habitica.helpers.NotificationOpenHandler
import com.habitrpg.android.habitica.helpers.PurchaseHandler
import com.habitrpg.android.habitica.helpers.SoundManager
import com.habitrpg.android.habitica.helpers.collectAsStateLifecycleAware
import com.habitrpg.android.habitica.interactors.DisplayItemDropUseCase
import com.habitrpg.android.habitica.interactors.NotifyUserUseCase
import com.habitrpg.android.habitica.interactors.ShareAvatarUseCase
import com.habitrpg.android.habitica.models.TutorialStep
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.models.user.UserQuestStatus
import com.habitrpg.android.habitica.ui.TutorialView
import com.habitrpg.android.habitica.ui.fragments.NavigationDrawerFragment
import com.habitrpg.android.habitica.ui.fragments.purchases.EventOutcomeSubscriptionBottomSheetFragment
import com.habitrpg.android.habitica.ui.theme.colors
import com.habitrpg.android.habitica.ui.viewmodels.AuthenticationViewModel
import com.habitrpg.android.habitica.ui.viewmodels.MainActivityViewModel
import com.habitrpg.android.habitica.ui.viewmodels.NotificationsViewModel
import com.habitrpg.android.habitica.ui.views.AppHeaderView
import com.habitrpg.android.habitica.ui.views.DeathOverlay
import com.habitrpg.android.habitica.ui.views.GroupPlanMemberList
import com.habitrpg.android.habitica.ui.views.HabiticaButton
import com.habitrpg.android.habitica.ui.views.HabiticaDrawerLayout
import com.habitrpg.android.habitica.ui.views.HabiticaSnackbar
import com.habitrpg.android.habitica.ui.views.SnackbarActivity
import com.habitrpg.android.habitica.ui.views.dialogs.QuestCompletedDialog
import com.habitrpg.android.habitica.ui.views.showAsBottomSheet
import com.habitrpg.android.habitica.ui.views.yesterdailies.YesterdailyDialog
import com.habitrpg.android.habitica.widget.AvatarStatsWidgetProvider
import com.habitrpg.android.habitica.widget.DailiesCountWidgetReceiver
import com.habitrpg.android.habitica.widget.DailiesWidgetProvider
import com.habitrpg.android.habitica.widget.HabitButtonWidgetProvider
import com.habitrpg.android.habitica.widget.TodoListWidgetProvider
import com.habitrpg.common.habitica.extensions.dpToPx
import com.habitrpg.common.habitica.extensions.getThemeColor
import com.habitrpg.common.habitica.extensions.observeOnce
import com.habitrpg.common.habitica.extensions.setScaledPadding
import com.habitrpg.common.habitica.helpers.ExceptionHandler
import com.habitrpg.common.habitica.helpers.LanguageHelper
import com.habitrpg.common.habitica.helpers.MainNavigationController
import com.habitrpg.common.habitica.helpers.launchCatching
import com.habitrpg.common.habitica.theme.HabiticaTheme
import com.habitrpg.common.habitica.views.AvatarView
import com.habitrpg.common.habitica.views.ComposableAvatarView
import com.habitrpg.shared.habitica.models.responses.MaintenanceResponse
import com.habitrpg.shared.habitica.models.responses.TaskScoringResult
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.util.Date
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

var mainActivityCreatedAt: Date? = null

@AndroidEntryPoint
open class MainActivity :
    BaseActivity(),
    SnackbarActivity {
    private var launchScreen: String? = null

    @Inject
    lateinit var crashReporter: CrashReporter

    @Inject
    internal lateinit var apiClient: ApiClient

    @Inject
    internal lateinit var soundManager: SoundManager

    @Inject
    internal lateinit var displayItemDropUseCase: DisplayItemDropUseCase

    @Inject
    internal lateinit var notifyUserUseCase: NotifyUserUseCase

    @Inject
    internal lateinit var taskRepository: TaskRepository

    @Inject
    internal lateinit var inventoryRepository: InventoryRepository

    @Inject
    internal lateinit var appConfigManager: AppConfigManager

    // Injecting it starts the billing connection, so pending purchases get processed and acknowledged on launch
    @Inject
    internal lateinit var purchaseHandler: PurchaseHandler

    @Inject
    lateinit var sharedPreferences: SharedPreferences

    lateinit var binding: ActivityMainBinding

    val snackbarContainer: ViewGroup
        get() = binding.content.snackbarContainer

    val notificationsViewModel: NotificationsViewModel by viewModels()
    val viewModel: MainActivityViewModel by viewModels()
    private val authenticationViewModel: AuthenticationViewModel by viewModels()
    private var sideAvatarView: AvatarView? = null
    private var drawerFragment: NavigationDrawerFragment? = null
    private var drawerLayout: HabiticaDrawerLayout? = null
    private var isPersistentDrawerMode: Boolean? = null
    private var statusBarAppearanceBeforeDrawer: Boolean? = null
    var drawerToggle: ActionBarDrawerToggle? = null
    var customMenuIcon: Int? = null
        set(value) {
            if (field == value) return
            field = value
            updateHomeIndicator()
        }
    var showBackButton: Boolean? = null
        set(value) {
            if (field == value) return
            field = value
            updateHomeIndicator()
        }

    // Read by ToolbarColorHelper so the custom icon keeps its own colors
    val isShowingCustomMenuIcon: Boolean
        get() = isPersistentDrawerMode != true && showBackButton != true && customMenuIcon != null

    private fun updateHomeIndicator() {
        if (isPersistentDrawerMode == true) {
            drawerToggle?.isDrawerIndicatorEnabled = false
            supportActionBar?.setDisplayHomeAsUpEnabled(false)
            return
        }
        val icon = customMenuIcon
        when {
            icon != null && showBackButton == true -> {
                drawerToggle?.isDrawerIndicatorEnabled = false
                drawerToggle?.setHomeAsUpIndicator(R.drawable.arrow_back)
            }

            icon != null -> {
                drawerToggle?.isDrawerIndicatorEnabled = false
                drawerToggle?.setHomeAsUpIndicator(icon)
            }

            else -> {
                drawerToggle?.isDrawerIndicatorEnabled = showBackButton != true
            }
        }
    }
    private var resumeFromActivity = false
    private var userQuestStatus = UserQuestStatus.NO_QUEST
    private var lastNotificationOpen: Long? = null
    private var privacyActivityShown = false
    private var showDeathOverlay by mutableStateOf(false)
    private var deathOverlayComposeView: ComposeView? = null

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (granted) {
                viewModel.pushNotificationManager.addPushDeviceUsingStoredToken()

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    !viewModel.sharedPreferences.getBoolean("prompted_exact_scheduling", false)
                ) {
                    val alarmManager =
                        this.getSystemService(ALARM_SERVICE) as? AlarmManager
                            ?: return@registerForActivityResult
                    if (!alarmManager.canScheduleExactAlarms()) {
                        val intent = Intent(ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        intent.data =
                            Uri.fromParts("package", applicationContext?.packageName, null)
                        startActivity(intent)
                    }
                }
            } else {
                viewModel.updateAllowPushNotifications(false)
            }
        }

    private val classSelectionResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            lifecycleScope.launch(ExceptionHandler.coroutine()) {
                userRepository.retrieveUser(false, true)
            }
        }

    val isAppBarExpanded: Boolean
        get() = binding.content.appbar.height - binding.content.appbar.bottom == 0

    override fun getLayoutResId(): Int = R.layout.activity_main

    override fun getContentView(layoutResId: Int?): View {
        binding = ActivityMainBinding.inflate(layoutInflater)
        return binding.root
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        if (BuildConfig.DEBUG) {
            mainActivityCreatedAt = Date()
        }
        super.onCreate(savedInstanceState)

        if (!viewModel.hostConfig.isInitialized) {
            // Auth loading is taking longer. Activity will recreate once it's there
            lifecycleScope.launchCatching {
                viewModel.hostConfig.awaitReady()
                if (!isFinishing && !isDestroyed) {
                    recreate()
                }
            }
            return
        }

        applyLaunchCredentials()

        val preferences = PreferenceManager.getDefaultSharedPreferences(this)
        val step = preferences.getInt("last_onboarding_step", 0)
        if (!viewModel.isAuthenticated ||
            step == OnboardingSteps.SETUP.id ||
            step == OnboardingSteps.USERNAME.id
        ) {
            val intent = Intent(this, OnboardingActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            return
        } else {
            Wearable.getCapabilityClient(this).addLocalCapability("provide_auth")
        }
        val headerPaddingTop = binding.content.headerView.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.content.headerView) { v, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = insets.top + headerPaddingTop)
            windowInsets
        }

        sideAvatarView = AvatarView(this, showBackground = true, showMount = false, showPet = false)

        viewModel.user.observe(this) {
            setUserData(it)
        }
        lifecycleScope.launchCatching {
            userRepository.getUserQuestStatus().collect {
                userQuestStatus = it
            }
        }
        val foundDrawerLayout = findViewById<ViewGroup>(R.id.drawer_layout)
        if (foundDrawerLayout is HabiticaDrawerLayout) {
            drawerLayout = foundDrawerLayout
            drawerFragment =
                supportFragmentManager.findFragmentById(R.id.navigation_drawer) as? NavigationDrawerFragment
            drawerFragment?.setUp(R.id.navigation_drawer, foundDrawerLayout, notificationsViewModel)

            drawerToggle =
                object : ActionBarDrawerToggle(
                    this,
                    foundDrawerLayout,
                    R.string.navigation_drawer_open,
                    R.string.navigation_drawer_close,
                ) {}
            // Set the drawer toggle as the DrawerListener
            drawerToggle?.let { foundDrawerLayout.addDrawerListener(it) }
            foundDrawerLayout.addDrawerListener(
                object : DrawerLayout.DrawerListener {
                    private var isOpeningDrawer: Boolean? = null

                    override fun onDrawerSlide(
                        drawerView: View,
                        slideOffset: Float,
                    ) {
                        if (slideOffset < 0.5f && isOpeningDrawer == null) {
                            updateDrawerStatusBar(true)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                window?.isNavigationBarContrastEnforced = true
                            }
                            isOpeningDrawer = true
                        } else if (slideOffset > 0.5f && isOpeningDrawer == null) {
                            updateDrawerStatusBar(false)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                window?.isNavigationBarContrastEnforced =
                                    !binding.content.bottomNavigation.isVisible
                            }
                            isOpeningDrawer = false
                        }
                    }

                    override fun onDrawerOpened(drawerView: View) {
                        hideKeyboard()
                        updateDrawerStatusBar(true)
                        isOpeningDrawer = null
                        drawerFragment?.updatePromo()
                    }

                    override fun onDrawerClosed(drawerView: View) {
                        updateDrawerStatusBar(false)
                        isOpeningDrawer = null
                    }

                    override fun onDrawerStateChanged(newState: Int) {
                    }
                },
            )

            updateDrawerBehavior()
        }

        setupNotifications()
        setupBottomnavigationLayoutListener()

        binding.content.headerView.setContent {
            HabiticaTheme {
                val user by viewModel.user.observeAsState(null)
                val teamPlan by viewModel.userViewModel.currentTeamPlan.collectAsStateLifecycleAware(
                    null,
                )
                val teamPlanMembers by viewModel.userViewModel.currentTeamPlanMembersData.observeAsState()
                val canShowTeamHeader: Boolean by viewModel.canShowTeamPlanHeader
                AppHeaderView(
                    user,
                    teamPlan = if (canShowTeamHeader) teamPlan else null,
                    teamPlanMembers = teamPlanMembers,
                    isMyProfile = true,
                    onAvatarClicked = {
                        showAsBottomSheet { dismiss ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.8f)
                                    .padding(22.dp),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.verticalScroll(rememberScrollState()),
                                ) {
                                    ComposableAvatarView(
                                        avatar = user,
                                    )
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(15.dp),
                                    ) {
                                        HabiticaButton(
                                            background = HabiticaTheme.colors.tintedUiSub,
                                            color = Color.White,
                                            modifier = Modifier.height(48.dp),
                                            onClick = {
                                                dismiss()
                                                MainNavigationController.navigate(
                                                    MainNavDirections.openProfileActivity(
                                                        user?.id ?: "",
                                                    ),
                                                )
                                            },
                                        ) {
                                            Text(stringResource(id = R.string.open_profile))
                                        }

                                        HabiticaButton(
                                            background = HabiticaTheme.colors.tintedUiSub,
                                            color = Color.White,
                                            modifier = Modifier.height(48.dp),
                                            onClick = {
                                                dismiss()
                                                MainNavigationController.navigate(R.id.avatarOverviewFragment)
                                            },
                                        ) {
                                            Text(stringResource(id = R.string.customize_avatar))
                                        }

                                        HabiticaButton(
                                            background = HabiticaTheme.colors.tintedUiSub,
                                            color = Color.White,
                                            modifier = Modifier.height(48.dp),
                                            onClick = {
                                                dismiss()
                                                user?.let {
                                                    val usecase = ShareAvatarUseCase()
                                                    lifecycleScope.launchCatching {
                                                        usecase.callInteractor(
                                                            ShareAvatarUseCase.RequestValues(
                                                                this@MainActivity,
                                                                it,
                                                                "Check out my avatar on Habitica!",
                                                                "avatar_bottomsheet",
                                                            ),
                                                        )
                                                    }
                                                }
                                            },
                                        ) {
                                            Text(stringResource(id = R.string.share_avatar))
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onMemberRowClicked = {
                        showAsBottomSheet { onClose ->
                            val group by viewModel.userViewModel.currentTeamPlanGroup.collectAsState(
                                null,
                            )
                            val members by viewModel.userViewModel.currentTeamPlanMembersData.observeAsState()
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.8f)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                GroupPlanMemberList(members, group) { member ->
                                    onClose()
                                    FullProfileActivity.open(member)
                                }
                            }
                        }
                    },
                    onClassSelectionClicked = {
                        val bundle = Bundle()
                        val isClassSelected = user?.flags?.classSelected ?: false
                        bundle.putBoolean("isClassSelected", isClassSelected)
                        bundle.putString("currentClass", user?.stats?.habitClass)
                        val intent = Intent(this@MainActivity, ClassSelectionActivity::class.java)
                        intent.putExtras(bundle)
                        classSelectionResult.launch(intent)
                    },
                )
            }
        }

        viewModel.onCreate()
        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navigationController = navHostFragment.navController
        MainNavigationController.setup(navigationController)
        navigationController.addOnDestinationChangedListener { _, destination, arguments ->
            updateToolbarTitle(
                destination,
                arguments,
            )
        }
    }

    override fun setTitle(title: CharSequence?) {
        binding.content.toolbarTitle.text = title
    }

    override fun setTitle(titleId: Int) {
        binding.content.toolbarTitle.text = getString(titleId)
    }

    private fun updateToolbarTitle(
        destination: NavDestination,
        arguments: Bundle?,
    ) {
        viewModel.getToolbarTitle(destination.id, destination.label, arguments?.getString("type")) {
            title = it
        }
        drawerFragment?.setSelection(destination.id, null, false)
    }

    override fun onSupportNavigateUp(): Boolean {
        hideKeyboard()
        onBackPressed()
        return true
    }

    private fun setupNotifications() {
        val channelId = "default"
        val channel =
            NotificationChannel(
                channelId,
                "Habitica Notifications",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        val manager = getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(channel)
    }

    private fun setupBottomnavigationLayoutListener() {
        binding.content.bottomNavigation.viewTreeObserver.addOnGlobalLayoutListener {
            if (binding.content.bottomNavigation.isVisible) {
                snackbarContainer.setPadding(
                    0,
                    0,
                    0,
                    binding.content.bottomNavigation.barHeight + 12.dpToPx(this),
                )
            } else {
                snackbarContainer.setPadding(0, 0, 0, 0)
            }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // Sync the toggle state after onRestoreInstanceState has occurred.
        drawerToggle?.syncState()

        if (savedInstanceState?.getBoolean(LAUNCH_SCREEN_HANDLED) != true) {
            launchScreen = viewModel.launchScreen
        }
        if (savedInstanceState?.containsKey(LAST_NOTIFICATION_OPEN) == true) {
            lastNotificationOpen = savedInstanceState.getLong(LAST_NOTIFICATION_OPEN)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(LAUNCH_SCREEN_HANDLED, launchScreen == null)
        lastNotificationOpen?.let { outState.putLong(LAST_NOTIFICATION_OPEN, it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        drawerToggle?.onConfigurationChanged(newConfig)
        updateDrawerBehavior()
    }

    override fun onMultiWindowModeChanged(
        isInMultiWindowMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        updateDrawerBehavior()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        binding.root.parent is DrawerLayout &&
            drawerToggle?.onOptionsItemSelected(item) == true ||
            if (item.itemId == android.R.id.home) {
                if (showBackButton == true) {
                    MainNavigationController.navigateBack()
                } else if (isPersistentDrawerMode != true) {
                    drawerFragment?.toggleDrawer()
                }
                true
            } else {
                super.onOptionsItemSelected(item)
            }

    // Lets UI tests start the app logged in, e.g. with Maestro's launchApp arguments.
    // Only in debug builds, since any app can start this activity with extras.
    private fun applyLaunchCredentials() {
        if (!BuildConfig.DEBUG) return
        val userID = intent.getStringExtra(LAUNCH_USER_ID)
        val apiKey = intent.getStringExtra(LAUNCH_API_KEY)
        intent.removeExtra(LAUNCH_USER_ID)
        intent.removeExtra(LAUNCH_API_KEY)
        if (userID.isNullOrBlank() || apiKey.isNullOrBlank()) return
        authenticationViewModel.saveTokens(apiKey, userID)
        // The account is already set up, so don't resume an unfinished onboarding
        PreferenceManager.getDefaultSharedPreferences(this).edit {
            putInt("last_onboarding_step", -1)
        }
    }

    override fun onResume() {
        super.onResume()
        if (drawerLayout?.isDrawerOpen(GravityCompat.START) == true) {
            updateDrawerStatusBar(true)
        }

        if (!viewModel.hostConfig.isInitialized) {
            // Will be recreated once auth is there
            return
        }

        viewModel.onResume()

        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navigationController = navHostFragment.navController

        if (Build.VERSION.SDK_INT >= 33) {
            observeNotificationPermission()
        }

        if (launchScreen == "/party") {
            viewModel.user.observeOnce(this) {
                if (viewModel.userViewModel.isUserInParty) {
                    MainNavigationController.navigate(R.id.partyFragment)
                }
            }
        }
        launchScreen = null

        if (!resumeFromActivity) {
            retrieveUser()
            this.checkMaintenance()
        }
        resumeFromActivity = false

        if ((intent.hasExtra("notificationIdentifier") || intent.hasExtra("openURL")) &&
            lastNotificationOpen !=
            intent.getLongExtra(
                "notificationTimeStamp",
                0,
            )
        ) {
            lastNotificationOpen = intent.getLongExtra("notificationTimeStamp", 0)
            val identifier = intent.getStringExtra("notificationIdentifier") ?: ""
            retrieveUser(true)
            NotificationOpenHandler.handleOpenedByNotification(identifier, intent)
        }

        if (binding.content.toolbarTitle.text
                ?.isNotBlank() != true
        ) {
            navigationController.currentDestination?.let { updateToolbarTitle(it, null) }
        }

        YesterdailyDialog.showDialogIfNeeded(
            this,
            viewModel.userViewModel.userID,
            userRepository,
            taskRepository,
        )

        val openTaskFormType = intent.getStringExtra(OPEN_TASK_FORM_TYPE)
        if (openTaskFormType != null && viewModel.isAuthenticated) {
            intent.removeExtra(OPEN_TASK_FORM_TYPE)
            val formIntent = Intent(this, TaskFormActivity::class.java)
            formIntent.putExtra(TaskFormActivity.TASK_TYPE_KEY, openTaskFormType)
            startActivity(formIntent)
        }
    }

    @RequiresApi(33)
    fun observeNotificationPermission() {
        viewModel.requestNotificationPermission.observe(this) { requestNotificationPermission ->
            if (requestNotificationPermission) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                viewModel.requestNotificationPermission.value = false
            }
        }
    }

    override fun onPause() {
        updateWidgets()
        super.onPause()
    }

    override fun startActivity(intent: Intent?) {
        resumeFromActivity = true
        super.startActivity(intent)
    }

    override fun startActivity(
        intent: Intent?,
        options: Bundle?,
    ) {
        resumeFromActivity = true
        super.startActivity(intent, options)
    }

    private fun updateWidgets() {
        updateWidget(AvatarStatsWidgetProvider::class.java)
        updateWidget(TodoListWidgetProvider::class.java)
        updateWidget(DailiesWidgetProvider::class.java)
        updateWidget(DailiesCountWidgetReceiver::class.java)
        updateWidget(HabitButtonWidgetProvider::class.java)
    }

    private fun updateWidget(widgetClass: Class<*>) {
        val intent = Intent(this, widgetClass)
        intent.action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
        val ids =
            AppWidgetManager
                .getInstance(application)
                .getAppWidgetIds(ComponentName(application, widgetClass))
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        sendBroadcast(intent)
    }

    fun navigate(transitionId: Int) {
        findNavController(R.id.nav_host_fragment).navigate(transitionId)
    }

    private fun setUserData(user: User?) {
        if (user != null) {
            val preferences = user.preferences
            val serverLanguage = preferences?.language
            val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)

            val savedLanguagePref = sharedPreferences.getString("language", null)

            val currentAppLocale = AppCompatDelegate.getApplicationLocales()
            val currentAppLanguageTag =
                if (!currentAppLocale.isEmpty) {
                    currentAppLocale[0]?.toLanguageTag()
                } else {
                    null
                }

            val currentAppLanguagePref =
                when (currentAppLanguageTag) {
                    "iw" -> "iw"
                    "hr-HR" -> "hr"
                    "in" -> "in"
                    "pt-PT" -> "pt"
                    "pt-BR" -> "pt_BR"
                    "en-GB" -> "en_GB"
                    "zh-TW" -> "zh_TW"
                    else -> currentAppLanguageTag?.replace("-", "_")
                }

            if (savedLanguagePref != null) {
                val savedLanguageTag = LanguageHelper.getLanguageTag(savedLanguagePref)
                if (currentAppLanguageTag != savedLanguageTag) {
                    val appLocale = LocaleListCompat.forLanguageTags(savedLanguageTag)
                    AppCompatDelegate.setApplicationLocales(appLocale)
                }

                if (serverLanguage != savedLanguagePref) {
                    lifecycleScope.launchCatching {
                        userRepository.updateLanguage(savedLanguagePref)
                    }
                }

                apiClient.languageCode = savedLanguagePref
            } else if (currentAppLanguagePref != null) {
                sharedPreferences.edit {
                    putString("language", currentAppLanguagePref)
                }

                if (serverLanguage != currentAppLanguagePref) {
                    lifecycleScope.launchCatching {
                        userRepository.updateLanguage(currentAppLanguagePref)
                    }
                }

                apiClient.languageCode = currentAppLanguagePref
            } else {
                sharedPreferences.edit {
                    putString("language", "en")
                }
                apiClient.languageCode = "en"
            }

            preferences?.sound?.let { soundManager.soundTheme = it }

            crashReporter.setCustomKey("day_start", "${user.preferences?.dayStart ?: 0}")
            crashReporter.setCustomKey(
                "timezone_offset",
                "${user.preferences?.timezoneOffset ?: 0}",
            )

            handleAnalyticsConsent(user)

            displayDeathDialogIfNeeded()
            YesterdailyDialog.showDialogIfNeeded(this, user.id, userRepository, taskRepository)

            val quest = user.party?.quest
            if (quest?.completed?.isNotBlank() == true) {
                lifecycleScope.launch(ExceptionHandler.coroutine()) {
                    val questContent =
                        inventoryRepository
                            .getQuestContent(user.party?.quest?.completed ?: "")
                            .firstOrNull()
                    if (questContent != null) {
                        QuestCompletedDialog.showWithQuest(
                            this@MainActivity,
                            questContent,
                            userRepository,
                        )
                    }
                    viewModel.updateUser("party.quest.completed", "")
                }
            }

            if (user.flags?.welcomed == false) {
                viewModel.updateUser("flags.welcomed", true)
            }

            val title = binding.content.toolbarTitle.text
            if (title.isBlank()) {
                viewModel.getToolbarTitle(0, null, null) { newTitle ->
                    this.title = newTitle
                }
            }

            if (user.preferences?.analyticsConsent == null && !privacyActivityShown) {
                privacyActivityShown = true
                val intent = Intent(this, PrivacyPreferencesActivity::class.java)
                startActivity(intent)
            }
        }
    }

    override fun onBackPressed() {
        if (drawerFragment?.isDrawerOpen == true) {
            drawerFragment?.closeDrawer()
        } else {
            try {
                super.onBackPressed()
            } catch (ignored: Exception) {
            }
        }
    }

    public override fun onDestroy() {
        userRepository.close()
        inventoryRepository.close()
        super.onDestroy()
    }

    internal fun displayTaskScoringResponse(data: TaskScoringResult?) {
        if (viewModel.user.value != null && data != null) {
            val damageValue =
                when (userQuestStatus) {
                    UserQuestStatus.QUEST_BOSS -> data.questDamage
                    else -> 0.0
                }
            lifecycleScope.launchCatching {
                notifyUserUseCase.callInteractor(
                    NotifyUserUseCase.RequestValues(
                        this@MainActivity,
                        snackbarContainer,
                        viewModel.user.value,
                        data.experienceDelta,
                        data.healthDelta,
                        data.goldDelta,
                        data.manaDelta,
                        damageValue,
                        data.hasLeveledUp,
                        data.level,
                    ),
                )
            }
        }

        val showItemsFound = userQuestStatus == UserQuestStatus.QUEST_COLLECT
        lifecycleScope.launchCatching {
            displayItemDropUseCase.callInteractor(
                DisplayItemDropUseCase.RequestValues(
                    data,
                    this@MainActivity,
                    snackbarContainer,
                    showItemsFound,
                ),
            )
        }
    }

    private var lastDeathDialogDisplay = 0L

    private fun displayDeathDialogIfNeeded() {
        if (!viewModel.userViewModel.isUserFainted) {
            return
        }

        val now = Date().time
        lifecycleScope.launch(context = Dispatchers.Main) {
            delay(1.seconds)
            if (!this@MainActivity.isFinishing && MainNavigationController.isReady && now - lastDeathDialogDisplay > 10000) {
                lastDeathDialogDisplay = now

                if (deathOverlayComposeView == null) {
                    val rootLayout = binding.root as? ViewGroup
                    deathOverlayComposeView =
                        ComposeView(this@MainActivity).apply {
                            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                            setContent {
                                HabiticaTheme {
                                    val user by viewModel.user.observeAsState(null)
                                    DeathOverlay(
                                        isVisible = showDeathOverlay,
                                        user = user,
                                        appConfigManager = appConfigManager,
                                        sharedPreferences = sharedPreferences,
                                        onSubscribeClick = {
                                            val subscriptionBottomSheet =
                                                EventOutcomeSubscriptionBottomSheetFragment().apply {
                                                    eventType =
                                                        EventOutcomeSubscriptionBottomSheetFragment.EVENT_DEATH_SCREEN
                                                }
                                            subscriptionBottomSheet.show(
                                                supportFragmentManager,
                                                EventOutcomeSubscriptionBottomSheetFragment.TAG,
                                            )
                                        },
                                        onUseSecondChanceClick = {
                                            sharedPreferences.edit {
                                                putLong("last_sub_revive", Date().time)
                                            }
                                            lifecycleScope.launch(ExceptionHandler.coroutine()) {
                                                userRepository.updateUser("stats.hp", 1)
                                                delay(1.seconds)
                                                HabiticaSnackbar.showSnackbar(
                                                    snackbarContainer,
                                                    getString(R.string.subscriber_benefit_success_faint),
                                                    HabiticaSnackbar.SnackbarDisplayType.SUBSCRIBER_BENEFIT,
                                                    isSubscriberBenefit = true,
                                                    duration = 2500,
                                                )
                                            }
                                        },
                                        onRefillHealthClick = {
                                            lifecycleScope.launch(ExceptionHandler.coroutine()) {
                                                val brokenItem = userRepository.revive()
                                                if (brokenItem != null) {
                                                    delay(500.milliseconds)
                                                    HabiticaSnackbar.showSnackbar(
                                                        snackbarContainer,
                                                        getString(
                                                            R.string.revive_broken_equipment,
                                                            brokenItem.text,
                                                        ),
                                                        HabiticaSnackbar.SnackbarDisplayType.BLACK,
                                                    )
                                                }
                                            }
                                        },
                                        onAnimationComplete = {},
                                        onDismissComplete = {
                                            showDeathOverlay = false
                                        },
                                    )
                                }
                            }
                        }
                    rootLayout?.addView(deathOverlayComposeView)
                }

                showDeathOverlay = true
            }
        }
    }

    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            drawerFragment?.openDrawer()
            return true
        }

        return super.onKeyUp(keyCode, event)
    }

    protected fun retrieveUser(forced: Boolean = false) {
        viewModel.retrieveUser(forced)
    }

    fun displayTutorialStep(
        step: TutorialStep,
        texts: List<String>,
        canBeDeferred: Boolean,
    ) {
        val view = TutorialView(this, step, viewModel)
        view.setTutorialTexts(texts)
        view.setCanBeDeferred(canBeDeferred)
        binding.content.overlayFrameLayout.children.forEach {
            if (it is TutorialView) {
                binding.content.overlayFrameLayout.removeView(it)
            }
        }
        binding.content.overlayFrameLayout.addView(view)
    }

    private fun checkMaintenance() {
        viewModel.ifNeedsMaintenance { maintenanceResponse ->
            if (maintenanceResponse.activeMaintenance == true) {
                val intent = createMaintenanceIntent(maintenanceResponse, false)
                startActivity(intent)
            } else {
                if (maintenanceResponse.minBuild != null) {
                    try {
                        val packageInfo = packageManager.getPackageInfo(packageName, 0)
                        @Suppress("DEPRECATION")
                        if (packageInfo.versionCode < (maintenanceResponse.minBuild ?: 0)) {
                            val intent = createMaintenanceIntent(maintenanceResponse, true)
                            startActivity(intent)
                        }
                    } catch (e: PackageManager.NameNotFoundException) {
                        ExceptionHandler.reportError(e)
                    }
                }
            }
        }
    }

    private fun createMaintenanceIntent(
        maintenanceResponse: MaintenanceResponse,
        isDeprecationNotice: Boolean,
    ): Intent {
        val intent = Intent(this, MaintenanceActivity::class.java)
        val data = Bundle()
        data.putString("title", maintenanceResponse.title)
        data.putString("imageUrl", maintenanceResponse.imageUrl)
        data.putString("description", maintenanceResponse.description)
        data.putBoolean("deprecationNotice", isDeprecationNotice)
        intent.putExtras(data)
        return intent
    }

    override fun snackbarContainer(): ViewGroup = snackbarContainer

    private var errorJob: Job? = null

    override fun showConnectionProblem(
        errorCount: Int,
        title: String?,
        message: String,
        isFromUserInput: Boolean,
    ) {
        if (errorCount == 1 && !isFromUserInput) {
            showSnackbar(
                title = title,
                content = message,
                displayType = HabiticaSnackbar.SnackbarDisplayType.FAILURE,
            )
        } else if (title != null) {
            super.showConnectionProblem(errorCount, title, message, isFromUserInput)
        } else {
            if (errorJob?.isCancelled == false) {
                // a new error resets the timer to hide the error message
                errorJob?.cancel()
            }
            binding.content.connectionIssueView.visibility = View.VISIBLE
            binding.content.connectionIssueTextview.text = message
            errorJob =
                lifecycleScope.launch(Dispatchers.Main) {
                    delay(1.minutes)
                    binding.content.connectionIssueView.visibility = View.GONE
                }
        }
    }

    override fun hideConnectionProblem() {
        if (errorJob?.isCancelled == false) {
            errorJob?.cancel()
        }
        lifecycleScope.launch(Dispatchers.Main) {
            if (binding.content.connectionIssueView.isVisible) {
                binding.content.connectionIssueView.visibility = View.GONE
            }
        }
    }

    fun updateToolbarInteractivity(titleInteractive: Boolean) {
        viewModel.canShowTeamPlanHeader.value = titleInteractive
        binding.content.toolbarTitle.background
            ?.alpha = if (titleInteractive) 255 else 0
        if (titleInteractive) {
            binding.content.toolbarTitle.setScaledPadding(this, 16, 4, 16, 4)
        } else {
            binding.content.toolbarTitle.setPadding(0)
        }
    }

    private fun handleAnalyticsConsent(user: User) {
        crashReporter.setAnalyticsConsent(user.preferences?.analyticsConsent)

        when (user.preferences?.analyticsConsent) {
            true -> {
                user.id?.let { crashReporter.setUserID(it) }
                sharedPreferences.edit { putBoolean("analytics_consent_given", true) }
            }

            false -> {
                sharedPreferences.edit { putBoolean("analytics_consent_given", false) }
            }

            null -> {}
        }
    }

    private fun updateDrawerStatusBar(isDrawerOpen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (isDrawerOpen && isPersistentDrawerMode != true) {
            if (statusBarAppearanceBeforeDrawer == null) {
                statusBarAppearanceBeforeDrawer = controller.isAppearanceLightStatusBars
            }
            controller.isAppearanceLightStatusBars =
                ColorUtils.calculateLuminance(getThemeColor(R.attr.menuHeaderText)) < 0.5
        } else {
            statusBarAppearanceBeforeDrawer?.let { controller.isAppearanceLightStatusBars = it }
            statusBarAppearanceBeforeDrawer = null
        }
    }

    private fun updateDrawerBehavior() {
        val layout = drawerLayout ?: return
        val contentView = binding.content.root
        val drawerWidth = resources.getDimensionPixelSize(R.dimen.drawer_width)
        findViewById<View>(R.id.navigation_drawer)?.let { drawerView ->
            if (drawerView.layoutParams.width != drawerWidth) {
                drawerView.updateLayoutParams { width = drawerWidth }
            }
        }

        val config = resources.configuration
        val shouldBePersistent =
            if (isInMultiWindowMode) {
                config.screenWidthDp >= PERSISTENT_DRAWER_MIN_WIDTH_DP
            } else {
                config.smallestScreenWidthDp >= PERSISTENT_DRAWER_MIN_WIDTH_DP
            }

        if (isPersistentDrawerMode != null && shouldBePersistent == isPersistentDrawerMode) return
        isPersistentDrawerMode = shouldBePersistent
        if (shouldBePersistent) {
            updateDrawerStatusBar(false)
        }

        val contentLayoutParams = contentView.layoutParams as? ViewGroup.MarginLayoutParams

        if (shouldBePersistent) {
            layout.isPersistentMode = true
            layout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_OPEN, GravityCompat.START)
            if (!layout.isDrawerOpen(GravityCompat.START)) {
                layout.openDrawer(GravityCompat.START, false)
            }
            layout.setScrimColor(android.graphics.Color.TRANSPARENT)
            contentLayoutParams?.marginStart = drawerWidth
            contentView.layoutParams = contentLayoutParams
            drawerToggle?.isDrawerIndicatorEnabled = false
            supportActionBar?.setDisplayHomeAsUpEnabled(false)
        } else {
            layout.isPersistentMode = false
            layout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START)
            if (layout.isDrawerOpen(GravityCompat.START)) {
                layout.closeDrawer(GravityCompat.START, false)
            }
            layout.setScrimColor(DEFAULT_SCRIM_COLOR)
            contentLayoutParams?.marginStart = 0
            contentView.layoutParams = contentLayoutParams
            supportActionBar?.setDisplayHomeAsUpEnabled(true)
            updateHomeIndicator()
        }

        drawerToggle?.syncState()
    }

    companion object {
        private const val PERSISTENT_DRAWER_MIN_WIDTH_DP = 600
        private const val DEFAULT_SCRIM_COLOR = 0x99000000.toInt()
        private const val LAUNCH_SCREEN_HANDLED = "launchScreenHandled"
        private const val LAST_NOTIFICATION_OPEN = "lastNotificationOpen"
        const val OPEN_TASK_FORM_TYPE = "openTaskFormType"
        const val LAUNCH_USER_ID = "userid"
        const val LAUNCH_API_KEY = "apikey"
    }
}
