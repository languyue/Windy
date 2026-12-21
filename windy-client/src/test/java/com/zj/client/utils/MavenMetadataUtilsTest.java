package com.zj.client.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 唯一快照仓库元数据解析回归：固定 SNAPSHOT 文件名在仓库中不存在，需要解析出带时间戳的实际文件名
 *
 * @author guyuelan
 */
public class MavenMetadataUtilsTest {

  @Test
  void shouldResolveJarFileNameFromSnapshotVersions() {
    String metadata = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
        + "<metadata modelVersion=\"1.1.0\">\n"
        + "  <groupId>com.windy</groupId>\n"
        + "  <artifactId>demo</artifactId>\n"
        + "  <version>1.0.0-SNAPSHOT</version>\n"
        + "  <versioning>\n"
        + "    <snapshot>\n"
        + "      <timestamp>20261219.145828</timestamp>\n"
        + "      <buildNumber>2</buildNumber>\n"
        + "    </snapshot>\n"
        + "    <snapshotVersions>\n"
        + "      <snapshotVersion>\n"
        + "        <extension>jar</extension>\n"
        + "        <value>1.0.0-20261219.145828-2</value>\n"
        + "      </snapshotVersion>\n"
        + "      <snapshotVersion>\n"
        + "        <extension>pom</extension>\n"
        + "        <value>1.0.0-20261219.145828-2</value>\n"
        + "      </snapshotVersion>\n"
        + "    </snapshotVersions>\n"
        + "  </versioning>\n"
        + "</metadata>";
    assertEquals("demo-1.0.0-20261219.145828-2.jar",
        MavenMetadataUtils.resolveSnapshotFileName(metadata, "demo", "1.0.0-SNAPSHOT", "jar"));
  }

  @Test
  void shouldFallbackToSnapshotTimestampWhenVersionsMissing() {
    String metadata = "<metadata>\n"
        + "  <groupId>com.windy</groupId>\n"
        + "  <artifactId>demo</artifactId>\n"
        + "  <version>1.0.0-SNAPSHOT</version>\n"
        + "  <versioning>\n"
        + "    <snapshot>\n"
        + "      <timestamp>20261219.145828</timestamp>\n"
        + "      <buildNumber>3</buildNumber>\n"
        + "    </snapshot>\n"
        + "    <snapshotVersions>\n"
        + "      <snapshotVersion>\n"
        + "        <extension>pom</extension>\n"
        + "        <value>1.0.0-20261219.145828-3</value>\n"
        + "      </snapshotVersion>\n"
        + "    </snapshotVersions>\n"
        + "  </versioning>\n"
        + "</metadata>";
    assertEquals("demo-1.0.0-20261219.145828-3.jar",
        MavenMetadataUtils.resolveSnapshotFileName(metadata, null, null, "jar"));
  }

  @Test
  void shouldUseFallbackCoordinateWhenMetadataMissingFields() {
    String metadata = "<metadata><versioning><snapshot><timestamp>20261219.145828</timestamp>"
        + "<buildNumber>1</buildNumber></snapshot></versioning></metadata>";
    assertEquals("demo-1.0.0-20261219.145828-1.jar",
        MavenMetadataUtils.resolveSnapshotFileName(metadata, "demo", "1.0.0-SNAPSHOT", "jar"));
  }

  @Test
  void shouldIgnoreClassifiedSnapshotVersion() {
    String metadata = "<metadata><artifactId>demo</artifactId><version>1.0.0-SNAPSHOT</version>"
        + "<versioning><snapshotVersions>"
        + "<snapshotVersion><classifier>sources</classifier><extension>jar</extension>"
        + "<value>1.0.0-20261219.145828-1</value></snapshotVersion>"
        + "</snapshotVersions></versioning></metadata>";
    assertNull(MavenMetadataUtils.resolveSnapshotFileName(metadata, null, null, "jar"));
  }

  @Test
  void shouldReturnNullForInvalidMetadata() {
    assertNull(MavenMetadataUtils.resolveSnapshotFileName("not xml", "demo", "1.0.0-SNAPSHOT",
        "jar"));
    assertNull(MavenMetadataUtils.resolveSnapshotFileName("", "demo", "1.0.0-SNAPSHOT", "jar"));
  }
}
