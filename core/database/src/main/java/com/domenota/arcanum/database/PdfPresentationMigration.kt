package com.domenota.arcanum.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_11_12=object:Migration(11,12){
    override fun migrate(db:SupportSQLiteDatabase){
        // Some historical fixtures reconstruct an earlier schema from a newer one.
        fun hasColumn(table:String,column:String)=db.query("PRAGMA table_info($table)").use{c->
            val index=c.getColumnIndexOrThrow("name")
            var found=false
            while(c.moveToNext())if(c.getString(index)==column)found=true
            found
        }
        if(!hasColumn("people","createdAt"))db.execSQL("ALTER TABLE people ADD COLUMN createdAt INTEGER")
        if(!hasColumn("media","pdfCoverSpec"))db.execSQL("ALTER TABLE media ADD COLUMN pdfCoverSpec TEXT")
        if(!hasColumn("media","continueHidden"))db.execSQL("ALTER TABLE media ADD COLUMN continueHidden INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE IF NOT EXISTS pdf_page_crops (
            mediaId TEXT NOT NULL,page INTEGER NOT NULL,leftEdge REAL NOT NULL,topEdge REAL NOT NULL,
            rightEdge REAL NOT NULL,bottomEdge REAL NOT NULL,PRIMARY KEY(mediaId,page),
            FOREIGN KEY(mediaId) REFERENCES media(id) ON UPDATE NO ACTION ON DELETE CASCADE)""")
    }
}
