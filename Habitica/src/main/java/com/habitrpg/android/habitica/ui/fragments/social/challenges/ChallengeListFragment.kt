package com.habitrpg.android.habitica.ui.fragments.social.challenges

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.habitrpg.android.habitica.R
import com.habitrpg.android.habitica.data.ChallengeRepository
import com.habitrpg.android.habitica.data.SocialRepository
import com.habitrpg.android.habitica.data.UserRepository
import com.habitrpg.android.habitica.databinding.FragmentRefreshRecyclerviewBinding
import com.habitrpg.android.habitica.extensions.toFilterGroups
import com.habitrpg.android.habitica.models.social.CategoryOption
import com.habitrpg.android.habitica.models.social.Challenge
import com.habitrpg.android.habitica.models.social.Group
import com.habitrpg.android.habitica.ui.adapter.social.ChallengesListViewAdapter
import com.habitrpg.android.habitica.ui.fragments.BaseFragment
import com.habitrpg.android.habitica.ui.helpers.SafeDefaultItemAnimator
import com.habitrpg.android.habitica.ui.viewmodels.MainUserViewModel
import com.habitrpg.common.habitica.helpers.EmptyItem
import com.habitrpg.common.habitica.helpers.MainNavigationController
import com.habitrpg.common.habitica.helpers.launchCatching
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import javax.inject.Inject

@AndroidEntryPoint
class ChallengeListFragment :
    BaseFragment<FragmentRefreshRecyclerviewBinding>(),
    androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener {
    @Inject
    lateinit var challengeRepository: ChallengeRepository

    @Inject
    lateinit var socialRepository: SocialRepository

    @Inject
    lateinit var userRepository: UserRepository

    @Inject
    lateinit var userViewModel: MainUserViewModel

    override var binding: FragmentRefreshRecyclerviewBinding? = null

    override fun createBinding(
        inflater: LayoutInflater,
        container: ViewGroup?,
    ): FragmentRefreshRecyclerviewBinding = FragmentRefreshRecyclerviewBinding.inflate(inflater, container, false)

    private var challengeAdapter: ChallengesListViewAdapter? = null
    private var viewUserChallengesOnly: Boolean = false

    private var nextPageToLoad = 0
    private var loadedAllData = false
    private val pagedChallengeIds = mutableSetOf<String>()
    private val shownPagedChallengeIds = mutableSetOf<String>()
    private var pagingGeneration = 0
    private var loadingPage = -1

    private var challenges: List<Challenge>? = null
    private var filterGroups: MutableList<Group>? = null
    private var categoryOptions: List<CategoryOption> = emptyList()

    private var filterOptions: ChallengeFilterOptions? = null

    fun setViewUserChallengesOnly(only: Boolean) {
        this.viewUserChallengesOnly = only
    }

    override fun onDestroy() {
        pagingGeneration += 1
        loadingPage = -1
        challengeRepository.close()
        socialRepository.close()
        userRepository.close()
        super.onDestroy()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState?.containsKey("viewUserChallengesOnly") == true) {
            viewUserChallengesOnly = savedInstanceState.getBoolean("viewUserChallengesOnly")
        }

        challengeAdapter = ChallengesListViewAdapter(viewUserChallengesOnly, userViewModel.userID)
        challengeAdapter?.onOpenChallengeFragment = { openDetailFragment(it) }
        filterOptions?.let { challengeAdapter?.filter(it) }
        binding?.refreshLayout?.setOnRefreshListener(this)

        if (viewUserChallengesOnly) {
            binding?.recyclerView?.emptyItem =
                EmptyItem(
                    getString(R.string.empty_challenge_list),
                    getString(R.string.empty_discover_description),
                )
        }
        binding?.recyclerView?.layoutManager =
            androidx.recyclerview.widget.LinearLayoutManager(this.activity)
        binding?.recyclerView?.adapter = challengeAdapter
        if (!viewUserChallengesOnly) {
            binding?.recyclerView?.setBackgroundResource(R.color.content_background)
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            socialRepository
                .getGroup(Group.TAVERN_ID)
                .combine(socialRepository.getUserGroups("guild")) { tavern, guilds ->
                    return@combine Pair(tavern, guilds)
                }.collect {
                    this@ChallengeListFragment.filterGroups = mutableListOf()
                    it.first?.let { tavern -> filterGroups?.add(tavern) }
                    filterGroups?.addAll(it.second)
                }
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            challengeRepository
                .getCategoryOptions()
                .filter { it.isNotEmpty() }
                .collect { categoryOptions ->
                    this@ChallengeListFragment.categoryOptions = categoryOptions
                }
        }

        viewLifecycleOwner.lifecycleScope.launchCatching {
            userRepository.getUser().collect { user ->
                user?.challenges?.let { memberships ->
                    challengeAdapter?.updateChallengeMemberships(memberships)
                }
            }
        }

        binding?.recyclerView?.itemAnimator = SafeDefaultItemAnimator()

        challengeAdapter?.updateUnfilteredData(visibleChallenges(challenges))
        loadLocalChallenges()

        binding?.recyclerView?.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    super.onScrollStateChanged(recyclerView, newState)

                    if (!recyclerView.canScrollVertically(1)) {
                        retrieveChallengesPage()
                    }
                }
            },
        )

        retrieveChallengesPage(true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("viewUserChallengesOnly", viewUserChallengesOnly)
        super.onSaveInstanceState(outState)
    }

    private fun openDetailFragment(challengeID: String) {
        MainNavigationController.navigate(
            ChallengesOverviewFragmentDirections.openChallengeDetail(
                challengeID,
            ),
        )
    }

    override fun onRefresh() {
        pagingGeneration += 1
        loadingPage = -1
        nextPageToLoad = 0
        loadedAllData = false
        retrieveChallengesPage(true)
    }

    private fun setRefreshing(state: Boolean) {
        binding?.refreshLayout?.isRefreshing = state
    }

    private fun loadLocalChallenges() {
        viewLifecycleOwner.lifecycleScope.launchCatching {
            val flow =
                if (viewUserChallengesOnly) {
                    challengeRepository.getUserChallenges()
                } else {
                    challengeRepository.getChallenges()
                }
            flow.collect { challenges ->
                if (challenges.isEmpty()) {
                    retrieveChallengesPage()
                }
                this@ChallengeListFragment.challenges = challenges
                if (updateShownPagedRows(challenges)) {
                    onRefresh()
                }
                challengeAdapter?.updateUnfilteredData(visibleChallenges(challenges))
            }
        }
    }

    private fun updateShownPagedRows(challenges: List<Challenge>): Boolean {
        if (viewUserChallengesOnly) {
            return false
        }
        val ids = challenges.mapNotNullTo(HashSet()) { it.id }
        val removed = loadingPage != 0 && shownPagedChallengeIds.any { !ids.contains(it) }
        shownPagedChallengeIds.retainAll(ids)
        pagedChallengeIds.filterTo(shownPagedChallengeIds) { ids.contains(it) }
        return removed
    }

    private fun visibleChallenges(challenges: List<Challenge>?): List<Challenge>? {
        val options = filterOptions
        val showsOwnChallenges =
            options != null &&
                ((options.showOwned && !options.notOwned) || (options.showParticipating && !options.notParticipating))
        if (challenges == null || viewUserChallengesOnly || pagedChallengeIds.isEmpty() || showsOwnChallenges) {
            return challenges
        }
        val lastPaged = challenges.indexOfLast { pagedChallengeIds.contains(it.id) }
        return if (lastPaged < 0) challenges else challenges.take(lastPaged + 1)
    }

    internal fun retrieveChallengesPage(forced: Boolean = false) {
        if ((!forced && binding?.refreshLayout?.isRefreshing == true) || loadedAllData || !this::challengeRepository.isInitialized) {
            return
        }
        val page = nextPageToLoad
        val generation = pagingGeneration
        setRefreshing(true)
        if (page == loadingPage) {
            return
        }
        loadingPage = page
        lifecycleScope.launchCatching({
            if (generation == pagingGeneration) {
                loadingPage = -1
                setRefreshing(false)
            }
        }) {
            val challenges = challengeRepository.retrieveChallenges(page, viewUserChallengesOnly)
            if (generation != pagingGeneration) {
                return@launchCatching
            }
            loadingPage = -1
            setRefreshing(false)
            if (challenges == null) {
                return@launchCatching
            }
            if (page == 0) {
                pagedChallengeIds.clear()
                shownPagedChallengeIds.clear()
            }
            challenges.mapNotNullTo(pagedChallengeIds) { it.id }
            if (challenges.size < 10) {
                loadedAllData = true
            }
            nextPageToLoad = page + 1
            val localChallenges = this@ChallengeListFragment.challenges
            localChallenges?.let { updateShownPagedRows(it) }
            challengeAdapter?.updateUnfilteredData(visibleChallenges(localChallenges))
        }
    }

    internal fun showFilterDialog() {
        activity?.let { activity ->
            val socialGroups = filterGroups ?: emptyList()
            val categoryGroups = categoryOptions.toFilterGroups()
            val allGroups: List<Group> = socialGroups + categoryGroups

            ChallengeFilterDialogHolder.showDialog(
                activity,
                allGroups,
                filterOptions,
            ) {
                changeFilter(it)
            }
        }
    }

    private fun changeFilter(challengeFilterOptions: ChallengeFilterOptions) {
        filterOptions = challengeFilterOptions
        challengeAdapter?.filter(challengeFilterOptions)
        challengeAdapter?.updateUnfilteredData(visibleChallenges(challenges))
        updateFilterBadge()
    }

    fun updateFilterBadge() {
        (parentFragment as? ChallengesOverviewFragment)?.updateFilterBadge(filterOptions)
    }
}
