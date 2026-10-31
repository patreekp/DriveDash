package com.patreek.drivedash.home.carplay.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [GridTileEntity::class], version = 3, exportSchema = false)
abstract class GridDatabase : RoomDatabase() {
    abstract fun gridTileDao(): GridTileDao

    companion object {
        @Volatile private var instance: GridDatabase? = null

        fun getInstance(context: Context): GridDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GridDatabase::class.java,
                    "grid_config.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(SEED_DEFAULT_LAYOUT)
                    .build().also { instance = it }
            }
    }
}

/**
 * Su installazione pulita Room crea direttamente lo schema v3 senza eseguire migrazioni: le
 * tile integrate (inserite solo da MIGRATION_1_2) non esisterebbero e la griglia resterebbe
 * senza Mappa/Musica/Calendario/Impostazioni — Impostazioni irraggiungibile. Stesso layout
 * iniziale della migrazione.
 */
private val SEED_DEFAULT_LAYOUT = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        fun builtIn(position: Int, name: String) = db.execSQL(
            "INSERT OR IGNORE INTO grid_tiles (position, kind, builtInName, isCustomIcon) VALUES ($position, 'BUILTIN', '$name', 0)"
        )
        builtIn(0, "MAPS")
        builtIn(1, "MUSIC")
        builtIn(2, "CALENDAR")
        for (slotIndex in 0 until 15) {
            db.execSQL("INSERT OR IGNORE INTO grid_tiles (position, kind, isCustomIcon) VALUES (${slotIndex + 3}, 'EMPTY', 0)")
        }
        builtIn(18, "SETTINGS")
    }
}

/**
 * v1 (grid_slots) teneva solo i 15 slot app, con le tile integrate (Mappa/Musica/Calendario/
 * Impostazioni) inserite a posizione fissa in codice a ogni render — nessun modo di
 * persisterne una posizione diversa. v2 (grid_tiles) unifica tutto in una sequenza di 19
 * posizioni globali (0..18), necessaria per il riordino drag-and-drop libero.
 *
 * Mappatura: stesso ordine che il vecchio codice applicava sempre (Mappa, Musica, Calendario,
 * poi i 15 slot app, poi Impostazioni) — qui diventa lo stato iniziale persistito, da quel
 * momento in poi modificabile dall'utente.
 */
private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE grid_tiles (
                position INTEGER NOT NULL PRIMARY KEY,
                kind TEXT NOT NULL,
                builtInName TEXT,
                packageName TEXT,
                className TEXT,
                customLabel TEXT,
                customIconPath TEXT,
                isCustomIcon INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL("INSERT INTO grid_tiles (position, kind, builtInName) VALUES (0, 'BUILTIN', 'MAPS')")
        db.execSQL("INSERT INTO grid_tiles (position, kind, builtInName) VALUES (1, 'BUILTIN', 'MUSIC')")
        db.execSQL("INSERT INTO grid_tiles (position, kind, builtInName) VALUES (2, 'BUILTIN', 'CALENDAR')")

        db.execSQL(
            """
            INSERT INTO grid_tiles (position, kind, packageName, className, customLabel, customIconPath, isCustomIcon)
            SELECT slotIndex + 3,
                   CASE WHEN packageName IS NULL THEN 'EMPTY' ELSE 'APP' END,
                   packageName, className, customLabel, customIconPath, isCustomIcon
            FROM grid_slots
            """.trimIndent()
        )

        // grid_slots non copriva necessariamente tutti gli slotIndex 0..14 (il vecchio
        // fillGaps() li sintetizzava a runtime se mancava la riga): qui vanno creati
        // esplicitamente, altrimenti la sequenza di posizioni avrebbe dei buchi.
        for (slotIndex in 0 until 15) {
            db.execSQL("INSERT OR IGNORE INTO grid_tiles (position, kind) VALUES (${slotIndex + 3}, 'EMPTY')")
        }

        db.execSQL("INSERT INTO grid_tiles (position, kind, builtInName) VALUES (18, 'BUILTIN', 'SETTINGS')")

        db.execSQL("DROP TABLE grid_slots")
    }
}

/** v3 aggiunge customIconPathDark, per la variante scura abbinata quando "tema icone
 * automatico" è attivo (vedi IconThemePreferenceRepository) — null per tutte le righe
 * esistenti, che semplicemente non ne avevano una. */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE grid_tiles ADD COLUMN customIconPathDark TEXT")
    }
}
