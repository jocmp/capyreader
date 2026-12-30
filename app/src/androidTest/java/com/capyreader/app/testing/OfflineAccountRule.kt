package com.capyreader.app.testing

import com.capyreader.app.loadAccountModules
import com.capyreader.app.preferences.AppPreferences
import com.capyreader.app.unloadAccountModules
import com.jocmp.capy.Account
import com.jocmp.capy.AccountManager
import com.jocmp.capy.ArticleFilter
import com.jocmp.capy.ArticleStatus
import com.jocmp.capy.accounts.Source
import com.jocmp.capy.common.TimeHelpers.nowUTC
import com.jocmp.capy.db.Database
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.unloadKoinModules
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * @param stubDelegate Replaces syncing with [delegate]. Pass `false` to keep the real local
 * account, in which case the test is responsible for serving its feeds, e.g. via MockWebServer.
 */
class OfflineAccountRule(
    private val markReadOnScroll: Boolean = false,
    private val stubDelegate: Boolean = true,
) : ExternalResource() {
    lateinit var delegate: OfflineAccountDelegate
        private set

    private val koin
        get() = GlobalContext.get()

    private val appPreferences
        get() = koin.get<AppPreferences>()

    private val accountManager
        get() = koin.get<AccountManager>()

    private var accountID = ""
    private var previousAccountID = ""
    private var previousMarkReadOnScroll = false
    private var previousFeedStatus = ArticleStatus.ALL
    private var previousLastList: ArticleFilter = Unread
    private var overrides: Module? = null

    fun star(articleID: String) {
        runBlocking { koin.get<Account>().addStar(articleID) }
    }

    override fun before() {
        previousAccountID = appPreferences.accountID.get()
        previousMarkReadOnScroll = appPreferences.articleListOptions.markReadOnScroll.get()
        previousFeedStatus = appPreferences.feedStatus.get()
        previousLastList = appPreferences.lastList.get()

        accountID = accountManager.createAccount(source = Source.LOCAL)

        appPreferences.accountID.set(accountID)
        appPreferences.articleListOptions.markReadOnScroll.set(markReadOnScroll)
        appPreferences.feedStatus.set(ArticleStatus.ALL)
        appPreferences.lastList.set(Unread)

        unloadAccountModules()
        loadAccountModules()

        val database = koin.get<Database>()
        val account = accountManager.findByID(id = accountID, database = database)!!
        account.preferences.lastRefreshedAt.set(nowUTC().toEpochSecond())

        if (!stubDelegate) {
            return
        }

        delegate = OfflineAccountDelegate(database)

        val offlineAccount = account.copy(delegate = delegate)

        overrides = module {
            single<Account> { offlineAccount }
        }.also(::loadKoinModules)
    }

    override fun after() {
        overrides?.let(::unloadKoinModules)
        unloadAccountModules()

        accountManager.removeAccount(accountID)

        appPreferences.accountID.set(previousAccountID)
        appPreferences.articleListOptions.markReadOnScroll.set(previousMarkReadOnScroll)
        appPreferences.feedStatus.set(previousFeedStatus)
        appPreferences.lastList.set(previousLastList)

        if (previousAccountID.isNotBlank()) {
            loadAccountModules()
        }
    }

    companion object {
        private val Unread = ArticleFilter.Articles(ArticleStatus.UNREAD)
    }
}
