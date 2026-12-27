package cbd.order_tracker.validation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;

import java.io.IOException;
import java.util.Arrays;

public class EnumNameDeserializer extends JsonDeserializer<Object> implements ContextualDeserializer {

	private final Class<?> enumType;

	public EnumNameDeserializer() {
		this(null);
	}

	private EnumNameDeserializer(Class<?> enumType) {
		this.enumType = enumType;
	}

	@Override
	public JsonDeserializer<?> createContextual(DeserializationContext context, BeanProperty property) {
		return new EnumNameDeserializer(property.getType().getRawClass());
	}

	@Override
	public Object deserialize(JsonParser parser, DeserializationContext context) throws IOException {
		if (!parser.hasToken(JsonToken.VALUE_STRING)) {
			return context.handleUnexpectedToken(enumType, parser);
		}
		String name = parser.getText();
		Object[] constants = enumType.getEnumConstants();
		return Arrays.stream(constants)
				.filter(constant -> ((Enum<?>) constant).name().equals(name))
				.findFirst()
				.orElseThrow(() -> context.weirdStringException(name, enumType, "not one of the accepted names"));
	}
}
