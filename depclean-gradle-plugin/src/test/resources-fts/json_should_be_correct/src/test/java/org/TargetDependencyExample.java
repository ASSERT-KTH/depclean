package org;

import org.apache.commons.io.FileUtils;

public class TargetDependencyExample {
  public long size() {
    return FileUtils.sizeOf(new java.io.File("."));
  }
}
