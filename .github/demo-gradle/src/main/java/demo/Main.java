package demo;

import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.databind.json.JsonMapper;

/** Uses jackson-databind and commons-lang3; guava is declared but never used. */
public class Main {

  public static void main(String[] args) {
    String name = StringUtils.capitalize(args.length > 0 ? args[0] : "depclean");
    System.out.println(JsonMapper.shared().writeValueAsString(Map.of("hello", name)));
  }
}
