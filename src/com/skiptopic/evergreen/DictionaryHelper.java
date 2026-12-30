/*
 * Copyright 2010 Google Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.skiptopic.evergreen;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.InputStream;
import java.io.OutputStream;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

public class DictionaryHelper extends SQLiteOpenHelper {

  private final Context mContext;
  private final File dbFile;
  private static final String DB_NAME = "trime.db";
  private static final File sd = new File("/sdcard");
  private static final int DB_VER = 2;
  private static final int BLK_SIZE = 1024;

  private final NotificationManager mNotifyManager;
  private final PendingIntent pendingIntent;
  private final int notify_id = 1;

  DictionaryHelper(Context context) {
    super(context, DB_NAME, null, DB_VER);
    mContext = context;
    dbFile = context.getDatabasePath(DB_NAME);
    pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(), 0);
    mNotifyManager = (NotificationManager)mContext.getSystemService(Context.NOTIFICATION_SERVICE);
    loadAssetsDB();
  }

  @Override
  public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
  }

  @Override
  public void onCreate(SQLiteDatabase db) {
  }

  private void toast(String title, String text) {
    Notification n = new Notification(R.drawable.smallicon, title, System.currentTimeMillis());
    n.setLatestEventInfo(mContext, title, text == null ? "" : text, pendingIntent);
    mNotifyManager.notify(notify_id, n);
  }

  private void loadAssetsDB() {
    if (dbFile.exists()) return;
    try {
      File parent = dbFile.getParentFile();
      if (parent != null) parent.mkdirs();
      File tmp = new File(parent, DB_NAME + ".tmp");
      if (tmp.exists()) tmp.delete();
      copyDatabase(mContext.getAssets().open(DB_NAME), tmp,
          mContext.getString(R.string.initdb_message));
      if (dbFile.exists()) dbFile.delete();
      if (!tmp.renameTo(dbFile)) {
        throw new RuntimeException("Error renaming " + tmp.getAbsolutePath());
      }
    } catch (Exception e) {
      throw new RuntimeException("Error creating source database", e);
    }
  }

  static String[] getImportNames() {
    FilenameFilter ff = new FilenameFilter() {
      public boolean accept(File dir, String fn) {
        return fn.endsWith(".db");
      }
    };
    String[] names = sd.list(ff);
    return names == null ? new String[0] : names;
  }

  private boolean copyDatabase(InputStream is, File outFile, String title) {
    boolean success = false;
    toast(title, "");
    try {
      OutputStream os = new FileOutputStream(outFile);
      byte[] buffer = new byte[BLK_SIZE];
      int n;
      int count = 0;
      while ((n = is.read(buffer)) > 0) {
        os.write(buffer, 0, n);
        count += n;
        if ((count % (100 * BLK_SIZE)) < BLK_SIZE) {
          toast(title, (count / 1024) + " KB");
        }
      }
      os.flush();
      os.close();
      is.close();
      success = true;
    } catch (Exception e) {
      throw new RuntimeException("Error copy database", e);
    } finally {
      mNotifyManager.cancel(notify_id);
    }
    return success;
  }

  public void importDatabase(final String s) {
    if (!s.endsWith(".db")) return;
    try {
      InputStream is = new FileInputStream(new File(sd, s));
      String title = String.format(mContext.getString(R.string.importdb_message), s);
      close();
      boolean success = copyDatabase(is, dbFile, title);
      if (success) toast(mContext.getString(R.string.importdb_success), s);
      else toast(mContext.getString(R.string.importdb_failure), s);
    } catch (Exception e) {
      throw new RuntimeException("Error import Database", e);
    }
  }
}
