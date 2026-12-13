/*
 * Copyright (C) 2026 B3Partners B.V.
 *
 * SPDX-License-Identifier: MIT
 */
package org.tailormap.api.geotools.featuresources;

import java.lang.invoke.MethodHandles;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.jdbc.NonIncrementingPrimaryKeyColumn;
import org.geotools.jdbc.PrimaryKey;
import org.geotools.jdbc.PrimaryKeyFinder;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Primary key finder that uses the primary key attribute configured in the feature type settings, for tables (or views)
 * for which the database has no primary key or unique index. Use it after the default finder of the datastore, so a
 * primary key found in the database or the primary key metadata table takes precedence.
 */
public class ConfiguredPrimaryKeyFinder extends PrimaryKeyFinder {
  private static final Logger logger =
      LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final Map<String, String> primaryKeyColumnsByTable;

  /**
   * @param primaryKeyColumnsByTable the primary key column name by table name
   */
  public ConfiguredPrimaryKeyFinder(Map<String, String> primaryKeyColumnsByTable) {
    this.primaryKeyColumnsByTable = Map.copyOf(primaryKeyColumnsByTable);
  }

  @Override
  public @Nullable PrimaryKey getPrimaryKey(JDBCDataStore store, String schema, String table, Connection cx)
      throws SQLException {
    String columnName = primaryKeyColumnsByTable.get(table);
    if (columnName == null) {
      return null;
    }
    DatabaseMetaData metaData = cx.getMetaData();
    ResultSet columns = metaData.getColumns(
        null,
        store.escapeNamePattern(metaData, schema),
        store.escapeNamePattern(metaData, table),
        store.escapeNamePattern(metaData, columnName));
    try {
      if (!columns.next()) {
        logger.warn("Configured primary key column \"{}\" not found in table \"{}\"", columnName, table);
        return null;
      }
      Class<?> type = store.getSQLDialect().getMapping(columns, cx);
      if (type == null) {
        type = store.getMapping(columns.getInt("DATA_TYPE"));
      }
      if (type == null) {
        type = Object.class;
      }
      logger.debug("Using configured primary key column \"{}\" for table \"{}\"", columnName, table);
      return new PrimaryKey(table, List.of(new NonIncrementingPrimaryKeyColumn(columnName, type)));
    } finally {
      store.closeSafe(columns);
    }
  }
}
