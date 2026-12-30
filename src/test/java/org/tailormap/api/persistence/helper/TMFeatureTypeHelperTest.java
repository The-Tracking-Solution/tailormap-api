/*
 * Copyright (C) 2023 B3Partners B.V.
 *
 * SPDX-License-Identifier: MIT
 */

package org.tailormap.api.persistence.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tailormap.api.persistence.helper.TMFeatureTypeHelper.getConfiguredAttributes;
import static org.tailormap.api.persistence.helper.TMFeatureTypeHelper.getNewFeatureGeometryType;
import static org.tailormap.api.persistence.helper.TMFeatureTypeHelper.getVisibleCombinationLists;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tailormap.api.persistence.Application;
import org.tailormap.api.persistence.TMFeatureType;
import org.tailormap.api.persistence.json.AppLayerSettings;
import org.tailormap.api.persistence.json.AppSettings;
import org.tailormap.api.persistence.json.AttributeDisplayType;
import org.tailormap.api.persistence.json.AttributeSettings;
import org.tailormap.api.persistence.json.CombinationList;
import org.tailormap.api.persistence.json.FeatureTypeSettings;
import org.tailormap.api.persistence.json.TMAttributeDescriptor;
import org.tailormap.api.persistence.json.TMAttributeType;
import org.tailormap.api.viewer.model.ColumnMetadata;
import tools.jackson.databind.json.JsonMapper;
import org.tailormap.api.persistence.json.TMGeometryType;

class TMFeatureTypeHelperTest {

  private static TMFeatureType featureType(TMAttributeType geometryType, TMGeometryType newFeatureGeometryType) {
    TMFeatureType ft = new TMFeatureType();
    ft.setAttributes(List.of(new TMAttributeDescriptor().name("geom").type(geometryType)));
    ft.setDefaultGeometryAttribute("geom");
    ft.setSettings(new FeatureTypeSettings().newFeatureGeometryType(newFeatureGeometryType));
    return ft;
  }

  @Test
  void new_feature_geometry_type_for_generic_geometry_attribute() {
    assertEquals(
        TMGeometryType.POLYGON,
        getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, TMGeometryType.POLYGON)));
    assertEquals(
        TMGeometryType.POINT,
        getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, TMGeometryType.POINT)));
  }

  @Test
  void new_feature_geometry_type_not_set() {
    assertNull(getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, null)));
  }

  @Test
  void new_feature_geometry_type_ignored_for_specific_geometry_attribute() {
    assertNull(getNewFeatureGeometryType(featureType(TMAttributeType.LINESTRING, TMGeometryType.POLYGON)));
  }

  @Test
  void new_feature_geometry_type_ignored_for_multi_geometry() {
    assertNull(getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, TMGeometryType.MULTIPOLYGON)));
  }

  @Test
  void new_feature_geometry_type_ignored_when_generic() {
    assertNull(getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, TMGeometryType.GEOMETRY)));
    assertNull(
        getNewFeatureGeometryType(featureType(TMAttributeType.GEOMETRY, TMGeometryType.GEOMETRY_COLLECTION)));
  }

  @Test
  void get_configured_attributes() {
    TMFeatureType ft = new TMFeatureType();
    final Function<String, TMAttributeDescriptor> att =
        (name) -> new TMAttributeDescriptor().name(name).comment("comment for " + name);
    ft.setAttributes(List.of(
        att.apply("a"),
        att.apply("b"),
        att.apply("c"),
        att.apply("d"),
        att.apply("e"),
        att.apply("f"),
        att.apply("m"),
        att.apply("n"),
        att.apply("o"),
        att.apply("q")));

    ft.setSettings(new FeatureTypeSettings()
        .putAttributeSettingsItem("d", new AttributeSettings().title("d title"))
        .addHideAttributesItem("b")
        .addHideAttributesItem("q")
        .addHideAttributesItem("o")
        .addAttributeOrderItem("c")
        .addAttributeOrderItem("d")
        .addAttributeOrderItem("e")
        .addAttributeOrderItem("o")
        .addAttributeOrderItem("a"));

    AppLayerSettings appLayerSettings = new AppLayerSettings();
    appLayerSettings.setHideAttributes(List.of("e", "f"));

    Map<String, TMFeatureTypeHelper.AttributeWithSettings> configuredAttributes =
        getConfiguredAttributes(ft, appLayerSettings);
    // Compare using Lists to explicitly check the ordering
    assertEquals(
        List.of(
            "c",
            "d",
            // "e" and "f" are hidden in app layer settings
            // "o" is hidden in feature type settings
            "a",
            // after ordered attributes, remaining attributes in original feature type order
            "m",
            "n"),
        new ArrayList<>(configuredAttributes.keySet()));

    assertEquals("d title", configuredAttributes.get("d").settings().getTitle());

    assertEquals(
        "comment for m",
        configuredAttributes.get("m").attributeDescriptor().getComment());
  }

  @Test
  void display_type_inherits_and_overrides_without_modifying_catalog() {
    TMFeatureType ft = new TMFeatureType()
        .setAttributes(
            List.of(new TMAttributeDescriptor().name("camera_url").type(TMAttributeType.STRING)))
        .setSettings(new FeatureTypeSettings()
            .putAttributeSettingsItem(
                "camera_url",
                new AttributeSettings().title("Camera").displayType(AttributeDisplayType.VIDEO)));
    AppLayerSettings settings = new AppLayerSettings();
    assertEquals(
        AttributeDisplayType.VIDEO,
        getConfiguredAttributes(ft, settings).get("camera_url").displayType());
    settings.putAttributeDisplayOverridesItem("camera_url", AttributeDisplayType.TEXT);
    assertEquals(
        AttributeDisplayType.TEXT,
        getConfiguredAttributes(ft, settings).get("camera_url").displayType());
    assertEquals(
        "Camera",
        getConfiguredAttributes(ft, settings)
            .get("camera_url")
            .settings()
            .getTitle());
    assertEquals(
        AttributeDisplayType.VIDEO,
        ft.getSettings().getAttributeSettings().get("camera_url").getDisplayType());
    // Removing an override must resume inheritance, rather than copying the old catalog value.
    settings.getAttributeDisplayOverrides().clear();
    ft.getSettings().getAttributeSettings().get("camera_url").setDisplayType(AttributeDisplayType.TEXT);
    assertEquals(
        AttributeDisplayType.TEXT,
        getConfiguredAttributes(ft, settings).get("camera_url").displayType());
  }

  @Test
  void defaults_to_text_and_layer_can_enable_video() {
    TMFeatureType ft = new TMFeatureType()
        .setAttributes(List.of(new TMAttributeDescriptor().name("url").type(TMAttributeType.STRING)));
    AppLayerSettings settings = new AppLayerSettings();
    assertEquals(
        AttributeDisplayType.TEXT,
        getConfiguredAttributes(ft, settings).get("url").displayType());
    settings.putAttributeDisplayOverridesItem("url", AttributeDisplayType.VIDEO);
    assertEquals(
        AttributeDisplayType.VIDEO,
        getConfiguredAttributes(ft, settings).get("url").displayType());
  }

  @Test
  void display_override_cannot_expose_hidden_or_unknown_attributes_or_play_non_strings() {
    TMFeatureType ft = new TMFeatureType()
        .setAttributes(List.of(
            new TMAttributeDescriptor().name("catalog_hidden").type(TMAttributeType.STRING),
            new TMAttributeDescriptor().name("layer_hidden").type(TMAttributeType.STRING),
            new TMAttributeDescriptor().name("number").type(TMAttributeType.INTEGER)))
        .setSettings(new FeatureTypeSettings().addHideAttributesItem("catalog_hidden"));
    AppLayerSettings settings = new AppLayerSettings()
        .addHideAttributesItem("layer_hidden")
        .putAttributeDisplayOverridesItem("catalog_hidden", AttributeDisplayType.VIDEO)
        .putAttributeDisplayOverridesItem("layer_hidden", AttributeDisplayType.VIDEO)
        .putAttributeDisplayOverridesItem("unknown", AttributeDisplayType.VIDEO)
        .putAttributeDisplayOverridesItem("number", AttributeDisplayType.VIDEO);
    var attributes = getConfiguredAttributes(ft, settings);
    assertEquals(List.of("number"), new ArrayList<>(attributes.keySet()));
    assertEquals(AttributeDisplayType.TEXT, attributes.get("number").displayType());
  }

  @Test
  void json_settings_and_viewer_metadata_round_trip() {
    JsonMapper mapper = new JsonMapper();
    FeatureTypeSettings catalog = mapper.readValue(
        "{\"attributeSettings\":{\"url\":{\"title\":\"Camera\",\"displayType\":\"video\"}}}",
        FeatureTypeSettings.class);
    FeatureTypeSettings restored = mapper.readValue(mapper.writeValueAsString(catalog), FeatureTypeSettings.class);
    assertEquals(
        AttributeDisplayType.VIDEO,
        restored.getAttributeSettings().get("url").getDisplayType());
    AppLayerSettings overrides =
        mapper.readValue("{\"attributeDisplayOverrides\":{\"url\":\"text\"}}", AppLayerSettings.class);
    assertEquals(
        AttributeDisplayType.TEXT,
        mapper.readValue(mapper.writeValueAsString(overrides), AppLayerSettings.class)
            .getAttributeDisplayOverrides()
            .get("url"));
    ColumnMetadata column =
        new ColumnMetadata().name("url").type(TMAttributeType.STRING).displayType(AttributeDisplayType.VIDEO);
    assertEquals(
        "video",
        mapper.readTree(mapper.writeValueAsString(column))
            .get("displayType")
            .asString());
    assertNull(mapper.readValue("{\"title\":\"Existing\"}", AttributeSettings.class)
        .getDisplayType());
  }

  @Test
  void application_settings_update_removes_overrides_instead_of_merging_stale_values() {
    JsonMapper mapper = new JsonMapper();
    Application app = new Application()
        .setSettings(new AppSettings()
            .putLayerSettingsItem(
                "layer",
                new AppLayerSettings()
                    .putAttributeDisplayOverridesItem("url", AttributeDisplayType.TEXT)
                    .putAttributeDisplayOverridesItem("other", AttributeDisplayType.VIDEO)));
    // Admin PATCH sends the complete settings object. Retain one override and remove the other.
    mapper.readerForUpdating(app)
        .readValue(
            "{\"settings\":{\"layerSettings\":{\"layer\":{\"attributeDisplayOverrides\":{\"other\":\"video\"}}}}}");
    assertEquals(
        Map.of("other", AttributeDisplayType.VIDEO),
        app.getSettings().getLayerSettings().get("layer").getAttributeDisplayOverrides());
    mapper.readerForUpdating(app)
        .readValue("{\"settings\":{\"layerSettings\":{\"layer\":{\"attributeDisplayOverrides\":{}}}}}");
    assertEquals(Map.of(), app.getSettings().getLayerSettings().get("layer").getAttributeDisplayOverrides());
  }

  private static final CombinationList GROUP_SPECIES = new CombinationList()
      .attributes(List.of("group", "species"))
      .rows(List.of(
          List.of("Birds", "House sparrow"),
          List.of("Birds", "Blackbird"),
          List.of("Mammals", "Badger"),
          List.of("Mammals", "Hedgehog"),
          List.of("Survey", "Badger")));
  private static final CombinationList GROUP_BEHAVIOUR = new CombinationList()
      .attributes(List.of("group", "behaviour"))
      .rows(List.of(
          List.of("Birds", "Singing"),
          List.of("Birds", "Dead"),
          List.of("Mammals", "Dead"),
          List.of("Mammals", "Tracks")));
  private static final CombinationList GROUP_STAGE = new CombinationList()
      .attributes(List.of("group", "stage"))
      .rows(List.of(List.of("Birds", "Egg"), List.of("Birds", "Adult")));
  private static final CombinationList GROUP_MATERIAL = new CombinationList()
      .attributes(List.of("group", "material"))
      .rows(List.of(List.of("Survey", "Camera"), List.of("Survey", "Trap")));

  private static TMFeatureType observationFeatureType() {
    TMFeatureType ft = new TMFeatureType();
    ft.setAttributes(Stream.of("group", "species", "behaviour", "stage", "material", "remark")
        .map(name -> new TMAttributeDescriptor().name(name))
        .toList());
    ft.setSettings(new FeatureTypeSettings()
        .combinationLists(List.of(GROUP_SPECIES, GROUP_BEHAVIOUR, GROUP_STAGE, GROUP_MATERIAL)));
    return ft;
  }

  @Test
  void visible_combination_lists_all_visible() {
    assertEquals(
        List.of(GROUP_SPECIES, GROUP_BEHAVIOUR, GROUP_STAGE, GROUP_MATERIAL),
        getVisibleCombinationLists(observationFeatureType(), new AppLayerSettings()));
  }

  @Test
  void visible_combination_lists_without_lists_hidden_in_feature_type_or_app_layer() {
    TMFeatureType ft = observationFeatureType();
    ft.getSettings().addHideAttributesItem("stage");
    AppLayerSettings appLayerSettings = new AppLayerSettings().hideAttributes(List.of("material"));
    assertEquals(List.of(GROUP_SPECIES, GROUP_BEHAVIOUR), getVisibleCombinationLists(ft, appLayerSettings));
  }

  @Test
  void visible_combination_lists_without_lists_with_attribute_no_longer_in_feature_type() {
    TMFeatureType ft = observationFeatureType();
    ft.setAttributes(ft.getAttributes().stream()
        .filter(attribute -> !attribute.getName().equals("behaviour"))
        .toList());
    assertEquals(
        List.of(GROUP_SPECIES, GROUP_STAGE, GROUP_MATERIAL),
        getVisibleCombinationLists(ft, new AppLayerSettings()));
  }

  @Test
  void visible_combination_lists_without_combination_lists() {
    TMFeatureType ft = observationFeatureType();
    ft.getSettings().setCombinationLists(null);
    assertTrue(getVisibleCombinationLists(ft, new AppLayerSettings()).isEmpty());
  }
}
