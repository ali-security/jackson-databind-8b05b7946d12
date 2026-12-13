package tools.jackson.databind.views;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonView;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonPOJOBuilder;
import tools.jackson.databind.testutil.DatabindTestUtil;

import static org.junit.jupiter.api.Assertions.*;

/**
 * [databind#5969] (BuilderBasedDeserializer unwrapped path): @JsonView bypass for
 * regular (non-creator) builder properties handled by
 * {@code BuilderBasedDeserializer.deserializeUsingPropertyBasedWithUnwrapped()}.
 *
 * A builder with a property-based creator and an {@code @JsonUnwrapped} member
 * routes through a dedicated method whose regular-property buffering branch did
 * not check {@code visibleInView}: a {@code @JsonView(Admin)} property seen before
 * the creator completes could be populated under a non-Admin view.
 */
public class BuilderUnwrappedViewBypassTest extends DatabindTestUtil
{
    static class PublicView {}
    static class AdminView extends PublicView {}

    public static class Address {
        @JsonView(PublicView.class)
        public String city;
    }

    @JsonDeserialize(builder = Account.Builder.class)
    public static class Account {
        public final String name;
        public final String password;
        public final Address address;

        Account(Builder b) {
            this.name = b.name;
            this.password = b.password;
            this.address = b.address;
        }

        @JsonPOJOBuilder(withPrefix = "set")
        public static class Builder {
            final String name;
            String password;
            Address address;

            @JsonCreator
            public Builder(@JsonProperty("name") @JsonView(PublicView.class) String name) {
                this.name = name;
            }

            @JsonView(AdminView.class)
            @JsonProperty("password")
            public void setPassword(String p) { this.password = p; }

            @JsonView(PublicView.class)
            @JsonUnwrapped
            public void setAddress(Address a) { this.address = a; }

            public Account build() { return new Account(this); }
        }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    // Negative control: AdminView populates everything.
    // ("password" is ordered before the creator property "name", so that it is
    // buffered by the regular-property branch before the creator completes)
    @Test
    public void testAdminView_negativeControl() throws Exception {
        Account a = MAPPER.readerWithView(AdminView.class)
                .forType(Account.class)
                .readValue("{\"password\":\"secret\",\"name\":\"alice\",\"city\":\"NY\"}");
        assertEquals("alice", a.name);
        assertEquals("secret", a.password);
        assertNotNull(a.address);
        assertEquals("NY", a.address.city);
    }

    // Formerly failing: under PublicView the @JsonView(AdminView) builder property
    // "password" must not be populated via the unwrapped property-based-creator path.
    @Test
    public void testRegularPropertyHonorsViewInBuilderUnwrappedPath() throws Exception {
        Account a = MAPPER.readerWithView(PublicView.class)
                .forType(Account.class)
                .readValue("{\"password\":\"BYPASS\",\"name\":\"alice\",\"city\":\"NY\"}");

        assertEquals("alice", a.name);
        assertNotNull(a.address);
        assertEquals("NY", a.address.city);
        assertNull(a.password,
                "[databind#5969] @JsonView(AdminView) builder property was populated " +
                "in PublicView via the unwrapped property-based-creator path. password = " + a.password);
    }
}
