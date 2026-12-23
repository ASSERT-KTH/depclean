import com.fasterxml.jackson.core.util.Separators;
import com.fasterxml.jackson.databind.util.JSONPObject;

public class Main {
  public JSONPObject wrap(Separators separators) {
    return new JSONPObject("callback", separators);
  }
}
