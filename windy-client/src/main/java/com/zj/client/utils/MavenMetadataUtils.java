package com.zj.client.utils;

import org.apache.commons.lang3.StringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;

/**
 * maven-metadata.xml 解析工具：将 SNAPSHOT 坐标转换为仓库内实际存储的文件名。
 *
 * <p>Nexus 等支持唯一快照的仓库会把 SNAPSHOT 制品保存为带时间戳与构建号的文件
 * （如 demo-1.0.0-20261219.145828-2.jar），固定名 demo-1.0.0-SNAPSHOT.jar 下载会 404，
 * 需要从 maven-metadata.xml 的 snapshotVersions 中解析实际文件名</p>
 *
 * @author guyuelan
 */
public final class MavenMetadataUtils {

  private static final String SNAPSHOT_SUFFIX = "-SNAPSHOT";

  private MavenMetadataUtils() {
  }

  /**
   * 解析 maven-metadata.xml 中指定扩展名（无 classifier）的快照实际文件名
   *
   * @param metadataXml maven-metadata.xml 内容
   * @param fallbackArtifactId metadata 缺失 artifactId 时的兜底值
   * @param fallbackVersion metadata 缺失 version 时的兜底值
   * @param extension 制品扩展名，如 jar
   * @return 实际文件名，如 demo-1.0.0-20261219.145828-2.jar；无法解析时返回 null
   */
  public static String resolveSnapshotFileName(String metadataXml, String fallbackArtifactId,
      String fallbackVersion, String extension) {
    if (StringUtils.isBlank(metadataXml) || StringUtils.isBlank(extension)) {
      return null;
    }
    try {
      Document document = newDocumentBuilder().parse(new InputSource(new StringReader(metadataXml)));
      Element root = document.getDocumentElement();
      if (root == null) {
        return null;
      }
      String artifactId = firstNonBlank(childText(root, "artifactId"), fallbackArtifactId);
      String version = firstNonBlank(childText(root, "version"), fallbackVersion);
      if (StringUtils.isBlank(artifactId)) {
        return null;
      }
      String snapshotValue = findSnapshotVersionValue(root, extension);
      if (StringUtils.isBlank(snapshotValue)) {
        snapshotValue = buildSnapshotValue(root, version);
      }
      if (StringUtils.isBlank(snapshotValue)) {
        return null;
      }
      return artifactId + "-" + snapshotValue + "." + extension;
    } catch (Exception e) {
      return null;
    }
  }

  private static DocumentBuilder newDocumentBuilder() throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setXIncludeAware(false);
    factory.setExpandEntityReferences(false);
    DocumentBuilder builder = factory.newDocumentBuilder();
    builder.setErrorHandler(new ErrorHandler() {
      @Override
      public void warning(SAXParseException exception) {
      }

      @Override
      public void error(SAXParseException exception) throws SAXParseException {
        throw exception;
      }

      @Override
      public void fatalError(SAXParseException exception) throws SAXParseException {
        throw exception;
      }
    });
    return builder;
  }

  private static String findSnapshotVersionValue(Element root, String extension) {
    NodeList versionNodes = root.getElementsByTagName("snapshotVersion");
    for (int i = 0; i < versionNodes.getLength(); i++) {
      Node node = versionNodes.item(i);
      if (!(node instanceof Element)) {
        continue;
      }
      Element element = (Element) node;
      String ext = childText(element, "extension");
      if (!extension.equalsIgnoreCase(ext)) {
        continue;
      }
      if (StringUtils.isNotBlank(childText(element, "classifier"))) {
        continue;
      }
      String value = childText(element, "value");
      if (StringUtils.isNotBlank(value)) {
        return value.trim();
      }
    }
    return null;
  }

  private static String buildSnapshotValue(Element root, String version) {
    if (StringUtils.isBlank(version)) {
      return null;
    }
    String timestamp = null;
    String buildNumber = null;
    NodeList snapshotNodes = root.getElementsByTagName("snapshot");
    for (int i = 0; i < snapshotNodes.getLength(); i++) {
      Node node = snapshotNodes.item(i);
      if (!(node instanceof Element)) {
        continue;
      }
      Element snapshot = (Element) node;
      timestamp = firstNonBlank(timestamp, childText(snapshot, "timestamp"));
      buildNumber = firstNonBlank(buildNumber, childText(snapshot, "buildNumber"));
      if (StringUtils.isNotBlank(timestamp) && StringUtils.isNotBlank(buildNumber)) {
        break;
      }
    }
    if (StringUtils.isBlank(timestamp) || StringUtils.isBlank(buildNumber)) {
      return null;
    }
    String baseVersion = StringUtils.endsWithIgnoreCase(version, SNAPSHOT_SUFFIX)
        ? version.substring(0, version.length() - SNAPSHOT_SUFFIX.length()) : version;
    return baseVersion + "-" + timestamp.trim() + "-" + buildNumber.trim();
  }

  private static String childText(Element parent, String tagName) {
    if (parent == null) {
      return null;
    }
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (child.getNodeType() == Node.ELEMENT_NODE && tagName.equals(child.getNodeName())) {
        String text = child.getTextContent();
        return text == null ? null : text.trim();
      }
    }
    return null;
  }

  private static String firstNonBlank(String... values) {
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value.trim();
      }
    }
    return null;
  }
}
