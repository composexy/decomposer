@file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "UnstableApiUsage")

package com.decomposer.compiler

import org.jetbrains.kotlin.com.intellij.openapi.project.Project
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension

@OptIn(ExperimentalCompilerApi::class, K1Deprecation::class, MessageCollectorAccess::class)
class DecomposerCompilerPluginRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String = "com.decomposer.compiler"

    override val supportsK2: Boolean = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        if (configuration[KEY_ENABLED] == false) return
        val messageCollector = configuration.get(
            CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY, MessageCollector.NONE
        )
        IrGenerationExtension.registerExtension(PreComposeExtension(messageCollector, configuration))
        IrGenerationExtension.registerExtension(PostComposeExtensions(messageCollector, configuration))
        CompilerConfigurationExtension.registerExtension(DecomposerConfigurationExtension())
    }

    private class DecomposerConfigurationExtension : CompilerConfigurationExtension {
        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
            @Suppress("UNCHECKED_CAST")
            val extensions = configuration.extensionsStorage
                ?.get(IrGenerationExtension) as? MutableList<Any> ?: return
            val pre = extensions.firstOrNull { it is PreComposeExtension } ?: return
            val post = extensions.firstOrNull { it is PostComposeExtensions } ?: return

            extensions.remove(pre)
            extensions.remove(post)
            val firstComposeIndex = extensions.indexOfFirst(::isComposeIrExtension)
            if (firstComposeIndex < 0) {
                extensions.add(0, pre)
                extensions.add(post)
                return
            }
            val lastComposeIndex = extensions.indexOfLast(::isComposeIrExtension)
            extensions.add(firstComposeIndex, pre)
            extensions.add(lastComposeIndex + 2, post)
        }

        private fun isComposeIrExtension(extension: Any): Boolean =
            extension::class.java.name.startsWith("androidx.compose.compiler.plugins.kotlin.")
    }
}
