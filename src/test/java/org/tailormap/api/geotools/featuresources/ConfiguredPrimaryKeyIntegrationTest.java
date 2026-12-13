/*
 * Copyright (C) 2026 B3Partners B.V.
 *
 * SPDX-License-Identifier: MIT
 */
package org.tailormap.api.geotools.featuresources;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import org.geotools.api.data.Query;
import org.geotools.api.data.SimpleFeatureSource;
import org.geotools.api.feature.simple.SimpleFeature;
import org.geotools.api.filter.FilterFactory;
import org.geotools.data.simple.SimpleFeatureIterator;
import org.geotools.factory.CommonFactoryFinder;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.tailormap.api.annotation.PostgresIntegrationTest;
import org.tailormap.api.persistence.TMFeatureSource;
import org.tailormap.api.persistence.TMFeatureType;
import org.tailormap.api.persistence.json.FeatureTypeSettings;
import org.tailormap.api.persistence.json.TMAttributeDescriptor;
import org.tailormap.api.repository.FeatureSourceRepository;

@PostgresIntegrationTest
class ConfiguredPrimaryKeyIntegrationTest {
  private static final FilterFactory ff = CommonFactoryFinder.getFilterFactory();

  @Autowired
  private FeatureSourceRepository featureSourceRepository;

  @Autowired
  private FeatureSourceFactoryHelper featureSourceFactoryHelper;

  /** A copy of a feature type that is not saved, with the given primary key attribute setting. */
  private TMFeatureType featureType(String featureSourceTitle, String name, @Nullable String primaryKeyAttribute) {
    TMFeatureSource featureSource =
        featureSourceRepository.getByTitle(featureSourceTitle).orElseThrow();
    return new TMFeatureType()
        .setName(name)
        .setFeatureSource(featureSource)
        .setSettings(new FeatureTypeSettings().primaryKeyAttribute(primaryKeyAttribute));
  }

  private static SimpleFeature firstFeature(SimpleFeatureSource fs) throws IOException {
    Query q = new Query(fs.getSchema().getTypeName());
    q.setMaxFeatures(1);
    try (SimpleFeatureIterator it = fs.getFeatures(q).features()) {
      return it.next();
    }
  }

  @Test
  @Transactional
  void configured_primary_key_gives_stable_feature_ids_for_table_without_primary_key() throws IOException {
    TMFeatureType tmft = featureType("PostGIS OSM", "osm_roads", "osm_id");
    SimpleFeatureSource fs = featureSourceFactoryHelper.openGeoToolsFeatureSource(tmft);
    try {
      SimpleFeature feature = firstFeature(fs);
      assertNotNull(feature.getAttribute("osm_id"));
      assertEquals("osm_roads." + feature.getAttribute("osm_id"), feature.getID());

      // The feature ID can be used to get the feature again, as the viewer does to refresh feature info
      try (SimpleFeatureIterator it =
          fs.getFeatures(ff.id(ff.featureId(feature.getID()))).features()) {
        assertEquals(feature.getID(), it.next().getID());
      }
    } finally {
      fs.getDataStore().dispose();
    }
  }

  @Test
  @Transactional
  void feature_ids_are_not_based_on_an_attribute_without_configured_primary_key() throws IOException {
    TMFeatureType tmft = featureType("PostGIS OSM", "osm_roads", null);
    SimpleFeatureSource fs = featureSourceFactoryHelper.openGeoToolsFeatureSource(tmft);
    try {
      SimpleFeature feature = firstFeature(fs);
      assertNotEquals("osm_roads." + feature.getAttribute("osm_id"), feature.getID());
    } finally {
      fs.getDataStore().dispose();
    }
  }

  @Test
  @Transactional
  void primary_key_from_database_takes_precedence_over_configured_primary_key() throws IOException {
    TMFeatureType saved = featureSourceRepository.getByTitle("PostGIS").orElseThrow().getFeatureTypes().stream()
        .filter(ft -> ft.getName().equals("bak"))
        .findFirst()
        .orElseThrow();
    String primaryKey = saved.getPrimaryKeyAttribute();
    assertNotNull(primaryKey);
    String otherAttribute = saved.getAttributes().stream()
        .map(TMAttributeDescriptor::getName)
        .filter(name -> !name.equals(primaryKey))
        .findFirst()
        .orElseThrow();

    TMFeatureType tmft = featureType("PostGIS", "bak", otherAttribute);
    SimpleFeatureSource fs = featureSourceFactoryHelper.openGeoToolsFeatureSource(tmft);
    try {
      SimpleFeature feature = firstFeature(fs);
      assertEquals("bak." + feature.getAttribute(primaryKey), feature.getID());
    } finally {
      fs.getDataStore().dispose();
    }
  }
}
