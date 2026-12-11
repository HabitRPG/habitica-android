package com.habitrpg.android.habitica.ui.fragments

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Outline
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.Insets
import androidx.core.os.bundleOf
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.SimpleItemAnimator
import com.habitrpg.android.habitica.MainNavDirections
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.ContentRepository
import com.habitrpg.android.habitica.data.InventoryRepository
import com.habitrpg.android.habitica.data.SocialRepository
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.databinding.DrawerMainBinding
import com.habitrpg.android.habitica.extensions.consumeWindowInsetsAbove30
import com.habitrpg.android.habitica.extensions.getMinuteOrSeconds
import com.habitrpg.android.habitica.extensions.getRemainingString
import com.habitrpg.android.habitica.extensions.getShortRemainingString
import com.habitrpg.android.habitica.helpers.AppConfigManager
import com.habitrpg.android.habitica.helpers.ClientConfigKey
import com.habitrpg.android.habitica.models.WorldStateEvent
import com.habitrpg.android.habitica.models.inventory.Item
import com.habitrpg.android.habitica.models.promotions.HabiticaPromotion
import com.habitrpg.android.habitica.models.promotions.PromoType
import com.habitrpg.android.habitica.models.user.Inbox
import com.habitrpg.android.habitica.models.user.User
import com.habitrpg.android.habitica.ui.activities.MainActivity
import com.habitrpg.android.habitica.ui.activities.NotificationsActivity
import com.habitrpg.android.habitica.ui.adapter.NavigationDrawerAdapter
import com.habitrpg.android.habitica.ui.menu.HabiticaDrawerItem
import com.habitrpg.android.habitica.ui.viewmodels.MainUserViewModel
import com.habitrpg.android.habitica.ui.viewmodels.NotificationsViewModel
import com.habitrpg.android.habitica.ui.views.HabiticaSnackbar
import com.habitrpg.common.habitica.extensions.dpToPx
import com.habitrpg.common.habitica.extensions.getThemeColor
import com.habitrpg.common.habitica.helpers.MainNavigationController
import com.habitrpg.common.habitica.helpers.launchCatching
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.toDuration

@AndroidEntryPoint
class NavigationDrawerFragment : DialogFragment() {
    private var binding: DrawerMainBinding? = null

    @Inject
    lateinit var socialRepository: SocialRepository

    @Inject
    lateinit var inventoryRepository: InventoryRepository

    @Inject
    lateinit var userRepository: UserRepository

    @Inject
    lateinit var configManager: AppConfigManager

    @Inject
    lateinit var contentRepository: ContentRepository

    @Inject
    lateinit var sharedPreferences: SharedPreferences

    @Inject
    lateinit var userViewModel: MainUserViewModel

    val notificationsViewModel: NotificationsViewModel by viewModels()

    private var activePromo: HabiticaPromotion? = null

    private var drawerLayout: DrawerLayout? = null
    private var fragmentContainerView: View? = null

    private lateinit var adapter: NavigationDrawerAdapter

    val isDrawerOpen: Boolean
        get() = drawerLayout?.isDrawerOpen(GravityCompat.START) ?: false

    private val shouldUsePersistentDrawer: Boolean
        get() {
            val activity = activity ?: return false
            val config = resources.configuration
            return if (activity.isInMultiWindowMode) {
                config.screenWidthDp >= PERSISTENT_DRAWER_MIN_WIDTH_DP
            } else {
                config.smallestScreenWidthDp >= PERSISTENT_DRAWER_MIN_WIDTH_DP
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        adapter = NavigationDrawerAdapter()
        super.onCreate(savedInstanceState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? = inflater.inflate(R.layout.drawer_main, container, false) as? ViewGroup

    private var updatingJobs = mutableMapOf<String, Job>()

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding = DrawerMainBinding.bind(view)

        binding?.recyclerView?.adapter = adapter
        binding?.recyclerView?.layoutManager =
            androidx.recyclerview.widget.LinearLayoutManager(context)
        (binding?.recyclerView?.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations =
            false
        initializeMenuItems()

        view.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(
                    view: View,
                    outline: Outline,
                ) {
                    val radius = if (shouldUsePersistentDrawer) 0 else CORNER_RADIUS_DP.dpToPx(view.context)
                    if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                        outline.setRoundRect(0, 0, view.width + radius, view.height, radius.toFloat())
                    } else {
                        outline.setRoundRect(-radius, 0, view.width, view.height, radius.toFloat())
                    }
                }
            }
        view.clipToOutline = true

        binding?.avatarWrapper?.let {
            it.isCirclular = false
            it.radius = AVATAR_RADIUS_DP.dpToPx(it.context).toFloat()
        }

        binding?.menuHeaderView?.let {
            val paddingStart = it.paddingStart
            val paddingTop = it.paddingTop
            ViewCompat.setOnApplyWindowInsetsListener(it) { v, windowInsets ->
                val insets =
                    windowInsets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    )
                v.updatePaddingRelative(
                    start = paddingStart + insets.startInset(v),
                    top = paddingTop + insets.top,
                )
                consumeWindowInsetsAbove30(windowInsets)
            }
        }

        binding?.recyclerView?.let {
            it.outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(
                        view: View,
                        outline: Outline,
                    ) {
                        val radius = CORNER_RADIUS_DP.dpToPx(view.context)
                        outline.setRoundRect(0, 0, view.width, view.height + radius, radius.toFloat())
                    }
                }
            it.clipToOutline = true
            val paddingBottom = it.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(it) { v, insets ->
                val bars =
                    insets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    )
                v.updatePaddingRelative(
                    start = bars.startInset(v),
                    bottom = paddingBottom + bars.bottom,
                )
                consumeWindowInsetsAbove30(insets)
            }
        }

        adapter.itemSelectedEvents = {
            setSelection(it.transitionId, it.bundle, true, it.preventReselect)
        }
        adapter.promoClosedSubject = {
            sharedPreferences.edit {
                putBoolean("hide$it", true)
            }
            updatePromo()
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            contentRepository
                .getWorldState()
                .combine(
                    inventoryRepository.getAvailableLimitedItems(),
                ) { state, items -> Pair(state, items) }
                .collect { (worldState, items) ->
                    val gearEvent = worldState.events.firstOrNull { it.gear }
                    createUpdatingJob("seasonal", {
                        gearEvent?.isCurrentlyActive == true || items.isNotEmpty()
                    }, {
                        val diff = (gearEvent?.end?.time ?: 0) - Date().time
                        if (diff < (1.toDuration(DurationUnit.HOURS).inWholeMilliseconds)) {
                            1.toDuration(
                                DurationUnit.SECONDS,
                            )
                        } else {
                            1.toDuration(DurationUnit.MINUTES)
                        }
                    }) {
                        updateSeasonalMenuEntries(gearEvent, items)
                    }

                    val birthdayEvent = configManager.getBirthdayEvent()
                    val item = getItemWithIdentifier(SIDEBAR_BIRTHDAY)
                    if (birthdayEvent != null && item == null) {
                        adapter.currentEvent = birthdayEvent
                        val birthdayItem = HabiticaDrawerItem(R.id.birthdayActivity, SIDEBAR_BIRTHDAY)
                        birthdayItem.itemViewType = 6
                        val newItems = mutableListOf<HabiticaDrawerItem>()
                        newItems.addAll(adapter.items)
                        newItems.add(0, birthdayItem)
                        adapter.updateItems(newItems)
                    } else if (birthdayEvent == null && item != null) {
                        item.isVisible = false
                        adapter.updateItem(item)
                    }
                    // Also sets the menu icon, so it shows at launch and not only after opening the drawer
                    updatePromo()
                    val season = worldState.getCurrentSeason()
                    if (season != null) {
                        getItemWithIdentifier(SIDEBAR_SHOPS_SEASONAL)?.let { seasonalItem ->
                            val seasonID =
                                when (season) {
                                    "winter" -> R.string.winter
                                    "spring" -> R.string.spring
                                    "summer" -> R.string.summer
                                    "fall" -> R.string.fall
                                    "nye" -> R.string.winter
                                    "birthday" -> R.string.winter
                                    "valentines" -> R.string.winter
                                    "habitoween" -> R.string.fall
                                    "thanksgiving" -> R.string.fall
                                    else -> R.string.open
                                }
                            seasonalItem.pillText = requireContext().getString(seasonID)
                            adapter.updateItem(seasonalItem)
                        }
                    }
                }
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            configManager.valueFlow(ClientConfigKey.hideChallenges).collect { hidden ->
                getItemWithIdentifier(SIDEBAR_CHALLENGES)?.let {
                    it.isVisible = !hidden
                    adapter.updateItem(it)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launchCatching {
            configManager.valueFlow(ClientConfigKey.showSubscriptionBanner).collect { updateSubscriptionPromo() }
        }

        userViewModel.user.observe(viewLifecycleOwner) {
            if (it != null) {
                updateUser(it)
            }
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            notificationsViewModel.getNotificationCount().collect {
                setNotificationsCount(it)
            }
        }
        viewLifecycleOwner.lifecycleScope.launchCatching {
            notificationsViewModel.getHasPartyNotification().collect {
                val partyMenuItem = getItemWithIdentifier(SIDEBAR_PARTY)
                partyMenuItem?.showBubble = it
            }
        }

        binding?.messagesButtonWrapper?.setOnClickListener {
            setSelection(
                R.id.inboxFragment,
                null,
                true,
                preventReselection = false,
            )
        }
        binding?.settingsButtonWrapper?.setOnClickListener {
            setSelection(
                R.id.prefsActivity,
                null,
                true,
                preventReselection = false,
            )
        }
        binding?.notificationsButtonWrapper?.setOnClickListener { startNotificationsActivity() }
    }

    private fun createUpdatingJob(
        key: String,
        endingCondition: () -> Boolean,
        delayFunc: () -> Duration,
        function: () -> Unit,
    ) {
        function()
        if (updatingJobs[key]?.isActive == true) {
            updatingJobs[key]?.cancel()
        }
        updatingJobs[key] =
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                while (endingCondition()) {
                    function()
                    delay(delayFunc())
                }
            }
    }

    private fun updateSeasonalMenuEntries(
        gearEvent: WorldStateEvent?,
        items: List<Item>,
    ) {
        val market = getItemWithIdentifier(SIDEBAR_SHOPS_MARKET) ?: return
        val item = items.firstOrNull()
        if (item?.event?.end?.after(Date()) == true) {
            market.pillText = context?.getString(R.string.something_new)
            market.subtitle = context?.getString(R.string.limited_potions_available)
        } else {
            market.pillText = null
            market.subtitle = null
        }
        adapter.updateItem(market)

        val shop = getItemWithIdentifier(SIDEBAR_SHOPS_SEASONAL) ?: return
        shop.subtitle = gearEvent?.end?.getRemainingString(requireContext().resources)
        adapter.updateItem(shop)
    }

    private fun getSeasonalShopIcon(season: String?): Int =
        when (season) {
            "spring" -> R.drawable.menu_seasonal_shop_spring
            "summer" -> R.drawable.menu_seasonal_shop_summer
            "fall", "habitoween", "thanksgiving" -> R.drawable.menu_seasonal_shop_fall
            "winter", "nye", "birthday", "valentines" -> R.drawable.menu_seasonal_shop_winter
            else -> {
                when (Calendar.getInstance().get(Calendar.MONTH)) {
                    Calendar.MARCH, Calendar.APRIL, Calendar.MAY -> R.drawable.menu_seasonal_shop_spring
                    Calendar.JUNE, Calendar.JULY, Calendar.AUGUST -> R.drawable.menu_seasonal_shop_summer
                    Calendar.SEPTEMBER, Calendar.OCTOBER, Calendar.NOVEMBER -> R.drawable.menu_seasonal_shop_fall
                    else -> R.drawable.menu_seasonal_shop_winter
                }
            }
        }

    private fun updateUser(user: User) {
        binding?.avatarView?.setOnClickListener {
            MainNavigationController.navigate(MainNavDirections.openProfileActivity(user.id ?: ""))
        }

        setMessagesCount(user.inbox)
        setSettingsCount(if (user.flags?.verifiedUsername != true) 1 else 0)
        setDisplayName(user.profile?.name)
        setUsername(user.formattedUsername)
        binding?.avatarView?.setAvatar(user)

        val userItems = user.items
        var hasSpecialItems = false
        if (userItems != null) {
            hasSpecialItems = userItems.hasTransformationItems
        }
        val level = user.stats?.lvl ?: 0
        val canHaveClass =
            user.preferences?.disableClasses != true &&
                (level < MIN_LEVEL_FOR_STATS || user.flags?.classSelected != false)
        val item = getItemWithIdentifier(SIDEBAR_SKILLS)
        if (item != null) {
            item.isVisible = canHaveClass || hasSpecialItems
            item.pillText =
                if (user.hasClass && level < HabiticaSnackbar.MIN_LEVEL_FOR_SKILLS && !hasSpecialItems) {
                    getString(R.string.unlock_lvl_11)
                } else {
                    null
                }
            adapter.updateItem(item)
        }
        val statsItem = getItemWithIdentifier(SIDEBAR_STATS)
        if (statsItem != null) {
            statsItem.isVisible = canHaveClass
            statsItem.isEnabled = level >= MIN_LEVEL_FOR_STATS
            statsItem.subtitle =
                if (level < MIN_LEVEL_FOR_STATS) getString(R.string.unlock_level, MIN_LEVEL_FOR_STATS) else null
            if (level >= MIN_LEVEL_FOR_STATS && (user.stats?.points ?: 0) > 0) {
                statsItem.pillText = user.stats?.points.toString()
            } else {
                statsItem.pillText = null
            }
            adapter.updateItem(statsItem)
        }

        val subscriptionItem = getItemWithIdentifier(SIDEBAR_SUBSCRIPTION)
        if (user.isSubscribed && user.purchased?.plan?.dateTerminated != null) {
            val terminatedCalendar = Calendar.getInstance()
            terminatedCalendar.time = user.purchased?.plan?.dateTerminated ?: Date()
            val msDiff = terminatedCalendar.timeInMillis - Calendar.getInstance().timeInMillis
            val daysDiff = TimeUnit.MILLISECONDS.toDays(msDiff)
            if (daysDiff <= 30) {
                context?.let {
                    subscriptionItem?.subtitle =
                        user.purchased
                            ?.plan
                            ?.dateTerminated
                            ?.getRemainingString(it.resources)
                    subscriptionItem?.subtitleTextColor =
                        when {
                            daysDiff <= 2 -> ContextCompat.getColor(it, R.color.red_100)
                            daysDiff <= 7 -> ContextCompat.getColor(it, R.color.brand_400)
                            else -> it.getThemeColor(R.attr.textColorSecondary)
                        }
                }
            }
        } else if (user.isSubscribed) {
            subscriptionItem?.subtitle = null
        } else {
            subscriptionItem?.subtitle = context?.getString(R.string.more_out_of_habitica)
        }

        subscriptionItem?.let { adapter.updateItem(it) }

        updateSubscriptionPromo()
        getItemWithIdentifier(SIDEBAR_NEWS)?.let {
            it.showBubble = user.flags?.newStuff ?: false
        }

        val partyMenuItem = getItemWithIdentifier(SIDEBAR_PARTY)
        if (user.hasParty && partyMenuItem?.bundle == null) {
            partyMenuItem?.transitionId = R.id.partyFragment
            partyMenuItem?.bundle = bundleOf(Pair("partyID", user.party?.id))
        } else if (!user.hasParty) {
            partyMenuItem?.transitionId = R.id.noPartyFragment
            partyMenuItem?.bundle = null
        }
    }

    override fun onDestroy() {
        socialRepository.close()
        inventoryRepository.close()
        userRepository.close()
        updatingJobs.forEach { it.value.cancel() }
        updatingJobs.clear()
        super.onDestroy()
    }

    private fun initializeMenuItems() {
        val items = ArrayList<HabiticaDrawerItem>()
        context?.let { context ->
            items.add(
                HabiticaDrawerItem(
                    R.id.tasksFragment,
                    SIDEBAR_TASKS,
                    context.getString(R.string.sidebar_tasks),
                    R.drawable.menu_tasks,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.skillsFragment,
                    SIDEBAR_SKILLS,
                    context.getString(R.string.sidebar_skills),
                    R.drawable.menu_skills,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.statsFragment,
                    SIDEBAR_STATS,
                    context.getString(R.string.sidebar_stats),
                    R.drawable.menu_stats,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.achievementsFragment,
                    SIDEBAR_ACHIEVEMENTS,
                    context.getString(R.string.sidebar_achievements),
                    R.drawable.menu_achievements,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    0,
                    SIDEBAR_SHOPS,
                    "",
                    isHeader = true,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.marketFragment,
                    SIDEBAR_SHOPS_MARKET,
                    context.getString(R.string.market),
                    R.drawable.menu_market,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.questShopFragment,
                    SIDEBAR_SHOPS_QUEST,
                    context.getString(R.string.questShop),
                    R.drawable.menu_quest_shop,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.customizationsShopFragment,
                    SIDEBAR_SHOPS_CUSTOMIZATIONS,
                    context.getString(R.string.customization_shop),
                    R.drawable.menu_customization_shop,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.seasonalShopFragment,
                    SIDEBAR_SHOPS_SEASONAL,
                    context.getString(R.string.seasonalShop),
                    getSeasonalShopIcon(null),
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.timeTravelersShopFragment,
                    SIDEBAR_SHOPS_TIMETRAVEL,
                    context.getString(R.string.timeTravelers),
                    R.drawable.menu_time_travelers_shop,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    0,
                    SIDEBAR_INVENTORY,
                    "",
                    isHeader = true,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.itemsFragment,
                    SIDEBAR_ITEMS,
                    context.getString(R.string.sidebar_items),
                    R.drawable.menu_items,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.equipmentOverviewFragment,
                    SIDEBAR_EQUIPMENT,
                    context.getString(R.string.sidebar_equipment),
                    R.drawable.menu_equipment,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.avatarOverviewFragment,
                    SIDEBAR_AVATAR,
                    context.getString(R.string.sidebar_avatar),
                    R.drawable.menu_avatar_customization,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.stableFragment,
                    SIDEBAR_STABLE,
                    context.getString(R.string.sidebar_stable),
                    R.drawable.menu_pets_mounts,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    0,
                    SIDEBAR_SOCIAL,
                    "",
                    isHeader = true,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.partyFragment,
                    SIDEBAR_PARTY,
                    context.getString(R.string.sidebar_party),
                    R.drawable.menu_party,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.challengesOverviewFragment,
                    SIDEBAR_CHALLENGES,
                    context.getString(R.string.sidebar_challenges),
                    R.drawable.menu_challenges,
                ).apply { isVisible = !configManager.value(ClientConfigKey.hideChallenges) },
            )
            items.add(
                HabiticaDrawerItem(
                    0,
                    SIDEBAR_PURCHASES,
                    "",
                    isHeader = true,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.gemPurchaseFragment,
                    SIDEBAR_GEMS,
                    context.getString(R.string.sidebar_gems),
                    R.drawable.menu_gems,
                    preventReselect = false,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.subscriptionPurchaseFragment,
                    SIDEBAR_SUBSCRIPTION,
                    context.getString(R.string.sidebar_subscription),
                    R.drawable.menu_subscription,
                    preventReselect = false,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    0,
                    SIDEBAR_ABOUT_HEADER,
                    "",
                    isHeader = true,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.newsFragment,
                    SIDEBAR_NEWS,
                    context.getString(R.string.sidebar_news),
                    R.drawable.menu_news,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.supportMainFragment,
                    SIDEBAR_HELP,
                    context.getString(R.string.sidebar_help),
                    R.drawable.menu_help,
                ),
            )
            items.add(
                HabiticaDrawerItem(
                    R.id.aboutFragment,
                    SIDEBAR_ABOUT,
                    context.getString(R.string.sidebar_about),
                ),
            )
        }

        val promoItem = HabiticaDrawerItem(R.id.subscriptionPurchaseFragment, SIDEBAR_PROMO)
        promoItem.itemViewType = 5
        promoItem.isVisible = false
        items.add(0, promoItem)

        val subscriptionPromoItem =
            HabiticaDrawerItem(R.id.subscriptionPurchaseFragment, SIDEBAR_SUBSCRIPTION_PROMO)
        subscriptionPromoItem.itemViewType = 2
        items.add(subscriptionPromoItem)
        adapter.updateItems(items)
        updateSubscriptionPromo()
    }

    private fun updateSubscriptionPromo() {
        val promoItem = getItemWithIdentifier(SIDEBAR_SUBSCRIPTION_PROMO) ?: return
        promoItem.isVisible =
            configManager.value(ClientConfigKey.showSubscriptionBanner) &&
            userViewModel.user.value?.isSubscribed != true
        adapter.updateItem(promoItem)
    }

    fun setSelection(
        transitionId: Int?,
        bundle: Bundle? = null,
        openSelection: Boolean = true,
        preventReselection: Boolean = true,
    ) {
        if (!shouldUsePersistentDrawer) {
            closeDrawer()
        }
        if (adapter.selectedItem != null &&
            adapter.selectedItem == transitionId &&
            bundle == null &&
            preventReselection
        ) {
            return
        }
        if (preventReselection) {
            adapter.selectedItem = transitionId
        }

        if (!openSelection) {
            return
        }

        if (transitionId != null) {
            MainNavigationController.navigateTopLevel(transitionId, bundle)
        }
    }

    private fun startNotificationsActivity() {
        if (!shouldUsePersistentDrawer) {
            closeDrawer()
        }

        val activity = activity as? MainActivity
        if (activity != null) {
            // NotificationsActivity will return a result intent with a notificationId if a
            // notification item was clicked
            val intent = Intent(activity, NotificationsActivity::class.java)
            notificationClickResult.launch(intent)
        }
    }

    private val notificationClickResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (it.resultCode == Activity.RESULT_OK) {
                (activity as? MainActivity)?.notificationsViewModel?.click(
                    it.data?.getStringExtra("notificationId") ?: "",
                    MainNavigationController,
                )
            }
        }

    /**
     * Users of this fragment must call this method to set UP the navigation drawer interactions.
     *
     * @param fragmentId   The android:id of this fragment in its activity's layout.
     * @param drawerLayout The DrawerLayout containing this fragment's UI.
     */
    fun setUp(
        fragmentId: Int,
        drawerLayout: DrawerLayout,
        viewModel: NotificationsViewModel,
    ) {
        fragmentContainerView = activity?.findViewById(fragmentId)
        this.drawerLayout = drawerLayout
        // set UP the drawer's list view with items and click listener
    }

    fun openDrawer() {
        val containerView = fragmentContainerView
        if (containerView != null && containerView.parent is DrawerLayout) {
            drawerLayout?.openDrawer(containerView)
        } else {
            containerView?.isVisible = true
        }
    }

    fun closeDrawer() {
        val containerView = fragmentContainerView
        if (containerView != null && containerView.parent is DrawerLayout) {
            drawerLayout?.closeDrawer(containerView)
        } else {
            containerView?.isVisible = false
        }
    }

    fun toggleDrawer() {
        val containerView = fragmentContainerView
        if (containerView != null && containerView.parent is DrawerLayout) {
            if (drawerLayout?.isDrawerOpen(containerView) == true) {
                closeDrawer()
            } else {
                openDrawer()
            }
        } else {
            containerView?.isVisible = containerView?.isVisible != true
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        view?.invalidateOutline()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding = null
    }

    private fun Insets.startInset(view: View): Int = if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) right else left

    private fun getItemWithIdentifier(identifier: String): HabiticaDrawerItem? = adapter.getItemWithIdentifier(identifier)

    private fun setDisplayName(name: String?) {
        if (!name.isNullOrEmpty()) {
            binding?.toolbarTitle?.text = name
        } else {
            binding?.toolbarTitle?.text = context?.getString(R.string.app_name)
        }
    }

    private fun setUsername(name: String?) {
        binding?.usernameTextView?.text = name
    }

    private fun setNotificationsCount(unreadNotifications: Int) {
        if (unreadNotifications == 0) {
            binding?.notificationsBadge?.visibility = View.GONE
        } else {
            binding?.notificationsBadge?.visibility = View.VISIBLE
            binding?.notificationsBadge?.text = unreadNotifications.toString()
        }
    }

    private fun setMessagesCount(inbox: Inbox?) {
        val numOfUnreadMessages = inbox?.newMessages ?: 0
        if (numOfUnreadMessages != 0) {
            binding?.messagesBadge?.visibility = View.VISIBLE
            binding?.messagesBadge?.text = numOfUnreadMessages.toString()
        } else {
            binding?.messagesBadge?.visibility = View.GONE
        }
    }

    private fun setSettingsCount(count: Int) {
        if (count == 0) {
            binding?.settingsBadge?.visibility = View.GONE
        } else {
            binding?.settingsBadge?.visibility = View.VISIBLE
            binding?.settingsBadge?.text = count.toString()
        }
    }

    fun updatePromo() {
        activePromo = configManager.activePromo()
        val promoItem = getItemWithIdentifier(SIDEBAR_PROMO) ?: return updateCustomMenuIcon()
        activePromo?.let { activePromo ->
            promoItem.isVisible =
                !sharedPreferences.getBoolean("hide${activePromo.identifier}", false)
            adapter.activePromo = activePromo
            var promotedItem: HabiticaDrawerItem? = null
            if (activePromo.promoType == PromoType.GEMS_AMOUNT || activePromo.promoType == PromoType.GEMS_PRICE) {
                promotedItem = getItemWithIdentifier(SIDEBAR_GEMS)
            }
            if (activePromo.promoType == PromoType.SUBSCRIPTION) {
                promotedItem = getItemWithIdentifier(SIDEBAR_SUBSCRIPTION)
            }
            if (promotedItem == null) return@let
            promotedItem.pillText = context?.getString(R.string.sale)
            promotedItem.pillBackground =
                context?.let { activePromo.pillBackgroundDrawable(it) }
            createUpdatingJob(activePromo.promoType.name, {
                activePromo.isActive
            }, {
                val diff =
                    (activePromo.endDate.time - Date().time).toDuration(DurationUnit.SECONDS)
                1.toDuration(diff.getMinuteOrSeconds())
            }) {
                if (activePromo.isActive) {
                    promotedItem.subtitle =
                        context?.getString(
                            R.string.sale_ends_in,
                            activePromo.endDate.getShortRemainingString(),
                        )
                    adapter.updateItem(promotedItem)
                } else {
                    promotedItem.subtitle = null
                    promotedItem.pillText = null
                    adapter.updateItem(promotedItem)
                    updateCustomMenuIcon()
                }
            }
        } ?: run {
            promoItem.isVisible = false
            getItemWithIdentifier(SIDEBAR_GEMS)?.pillText = null
            getItemWithIdentifier(SIDEBAR_SUBSCRIPTION)?.pillText = null
        }
        adapter.updateItem(promoItem)
        updateCustomMenuIcon()
    }

    // Single place that decides the menu icon: birthday wins, then a visible, active promo
    private fun updateCustomMenuIcon() {
        val promoVisible = getItemWithIdentifier(SIDEBAR_PROMO)?.isVisible == true
        (activity as? MainActivity)?.customMenuIcon =
            if (configManager.getBirthdayEvent() != null) {
                R.drawable.menu_birthday
            } else {
                activePromo?.takeIf { it.isActive && promoVisible }?.customMenuIcon
            }
    }

    companion object {
        private const val PERSISTENT_DRAWER_MIN_WIDTH_DP = 600
        private const val MIN_LEVEL_FOR_STATS = 10
        private const val CORNER_RADIUS_DP = 28
        private const val AVATAR_RADIUS_DP = 10

        const val SIDEBAR_TASKS = "tasks"
        const val SIDEBAR_SKILLS = "skills"
        const val SIDEBAR_STATS = "stats"
        const val SIDEBAR_ACHIEVEMENTS = "achievements"
        const val SIDEBAR_SHOPS = "shops"
        const val SIDEBAR_SOCIAL = "social"
        const val SIDEBAR_PARTY = "party"
        const val SIDEBAR_CHALLENGES = "challenges"
        const val SIDEBAR_INVENTORY = "inventory"
        const val SIDEBAR_SHOPS_MARKET = "market"
        const val SIDEBAR_SHOPS_QUEST = "questShop"
        const val SIDEBAR_SHOPS_CUSTOMIZATIONS = "customizationsShop"
        const val SIDEBAR_SHOPS_SEASONAL = "seasonalShop"
        const val SIDEBAR_SHOPS_TIMETRAVEL = "timeTravelersShop"
        const val SIDEBAR_AVATAR = "avatar"
        const val SIDEBAR_EQUIPMENT = "equipment"
        const val SIDEBAR_ITEMS = "items"
        const val SIDEBAR_STABLE = "stable"
        const val SIDEBAR_GEMS = "gems"
        const val SIDEBAR_SUBSCRIPTION = "subscription"
        const val SIDEBAR_SUBSCRIPTION_PROMO = "subscriptionpromo"
        const val SIDEBAR_PURCHASES = "purchases"
        const val SIDEBAR_BIRTHDAY = "birthday"
        const val SIDEBAR_PROMO = "promo"
        const val SIDEBAR_ABOUT_HEADER = "about_header"
        const val SIDEBAR_NEWS = "news"
        const val SIDEBAR_HELP = "help"
        const val SIDEBAR_ABOUT = "about"

        private const val STATE_SELECTED_POSITION = "selected_navigation_drawer_position"
    }
}
