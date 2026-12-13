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
 * [databind#5971] (BuilderBasedDeserializer unwrapped path): @JsonView bypass for
 * creator parameters of a builder handled by
 * {@code BuilderBasedDeserializer.deserializeUsingPropertyBasedWithUnwrapped()}.
 *
 * A builder with a property-based creator and an {@code @JsonUnwrapped} member
 * routes through a dedicated method whose creator-property branch did not check
 * {@code visibleInView}: a {@code @JsonView(Admin)} creator parameter could be
 * populated under a non-Admin view.
 */
public class BuilderUnwrappedCreatorViewBypass5971Test extends DatabindTestUtil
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
        public final String secret;
        public final Address address;

        Account(Builder b) {
            this.name = b.name;
            this.secret = b.secret;
            this.address = b.address;
        }

        @JsonPOJOBuilder(withPrefix = "set")
        public static class Builder {
            final String name;
            final String secret;
            Address address;

            @JsonCreator
            public Builder(@JsonProperty("name") @JsonView(PublicView.class) String name,
                    @JsonProperty("secret") @JsonView(AdminView.class) String secret) {
                this.name = name;
                this.secret = secret;
            }

            @JsonView(PublicView.class)
            @JsonUnwrapped
            public void setAddress(Address a) { this.address = a; }

            public Account build() { return new Account(this); }
        }
    }

    private final ObjectMapper MAPPER = newJsonMapper();

    // Negative control: AdminView populates the view-restricted creator parameter.
    @Test
    public void testAdminView_negativeControl() throws Exception {
        Account a = MAPPER.readerWithView(AdminView.class)
                .forType(Account.class)
                .readValue("{\"name\":\"alice\",\"secret\":\"sssh\",\"city\":\"NY\"}");
        assertEquals("alice", a.name);
        assertEquals("sssh", a.secret);
        assertNotNull(a.address);
        assertEquals("NY", a.address.city);
    }

    // Formerly failing: under PublicView the @JsonView(AdminView) creator parameter
    // "secret" must not be populated via the builder unwrapped path.
    @Test
    public void testCreatorPropertyHonorsViewInBuilderUnwrappedPath() throws Exception {
        Account a = MAPPER.readerWithView(PublicView.class)
                .forType(Account.class)
                .readValue("{\"name\":\"alice\",\"secret\":\"BYPASS\",\"city\":\"NY\"}");
        assertEquals("alice", a.name);
        assertNotNull(a.address);
        assertEquals("NY", a.address.city);
        assertNull(a.secret,
                "[databind#5971] @JsonView(AdminView) builder creator parameter was populated "
                + "in PublicView. secret = " + a.secret);
    }
}
