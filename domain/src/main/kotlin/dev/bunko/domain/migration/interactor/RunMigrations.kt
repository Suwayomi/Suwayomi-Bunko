/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.migration.interactor

import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.core.prefs.SecretCipher
import dev.bunko.domain.BuildConfig
import dev.bunko.domain.migration.MigrationScope
import dev.bunko.domain.migration.MigrationStep
import dev.bunko.domain.migration.PreferenceMigrations
import dev.bunko.domain.migration.service.MigrationPreferences
import me.tatarka.inject.annotations.Inject

@Inject
class RunMigrations(
    private val migrationPreferences: MigrationPreferences,
    private val preferenceFactory: PreferenceStoreFactory,
) {
    fun runMigrations(
        steps: List<MigrationStep> = PreferenceMigrations.steps,
        current: Int = BuildConfig.MIGRATION_CODE,
        cipher: SecretCipher = SecretCipher.Keystore,
    ): Int? {
        val stored = maxOf(migrationPreferences.version().get(), migrationPreferences.appVersion().get())
        if (stored >= current) return null
        val scope = MigrationScope(preferenceFactory::settings, cipher)
        steps.filter { it.version in (stored + 1)..current }.forEach { it.run(scope) }
        val reverted = scope.reverted()
        if (reverted.isNotEmpty()) {
            val earlier = migrationPreferences.reverted().get()
            migrationPreferences.reverted().set(earlier + reverted.filter { it !in earlier })
        }
        migrationPreferences.version().set(current)
        migrationPreferences.appVersion().delete()
        return stored
    }
}
