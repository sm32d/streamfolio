package uk.sume.streamfolio.ui.navigation

import androidx.navigation.NavController
import uk.sume.streamfolio.data.model.Article
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import java.net.URLEncoder

/** Window width (dp) from which Home, Search and Saved show the list and the article side by side. */
const val SPLIT_PANE_MIN_WIDTH_DP = 840

/** Width of the list pane in the two-pane layout. */
const val SPLIT_LIST_PANE_WIDTH_DP = 380

/**
 * Opens [article]: in the two-pane layout it becomes the selected story in the article pane,
 * otherwise it is pushed as the full-screen `detail_screen/<url>` route.
 */
fun NavController.openArticle(viewModel: NewsViewModel, article: Article) {
    viewModel.selectArticleForDetail(article)
    if (viewModel.isSplitLayoutActive) {
        viewModel.selectSplitArticle(article.link)
    } else {
        navigate("detail_screen/${URLEncoder.encode(article.link, "UTF-8")}")
    }
}
