package app.secondbrain.ui

import kotlinx.serialization.Serializable

@Serializable object AddRoute
@Serializable object SearchRoute
@Serializable object BrainRoute
@Serializable object SettingsRoute
@Serializable data class DetailRoute(val id: Long)
@Serializable object CollectionsRoute
/** Either a shelf by name, or everything carrying a tag. */
@Serializable data class ShelfRoute(val shelf: String = "", val tag: String = "")
@Serializable object TagRulesRoute
/** An empty name starts a new tag. */
@Serializable data class TagRuleRoute(val name: String = "")
