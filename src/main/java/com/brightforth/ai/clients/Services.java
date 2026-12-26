package com.brightforth.ai.clients;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Reads from the other Brightforth services with the signed-in person's own token, so the assistant sees exactly what
 * that person could see in the app and nothing else. Only the addresses listed here can be asked for, and only with GET.
 */
@Component
public class Services {

    private record Source(String service, String path, String about, List<String> params) {
    }

    private static final Map<String, Source> SOURCES = new LinkedHashMap<>();

    private static void add(String name, String service, String path, String about, String... params) {
        SOURCES.put(name, new Source(service, path, about, List.of(params)));
    }

    static {
        add("me", "auth", "/api/v1/auth/me", "their name, email, phone, role and account state");
        add("visibility", "auth", "/api/v1/auth/visibility", "what others can see on their profile");
        add("person", "auth", "/api/v1/auth/people/{id}", "public details of one member");
        add("sessions", "auth", "/api/v1/auth/security/sessions", "devices signed in");
        add("security_activity", "auth", "/api/v1/auth/security/activity", "recent security events");
        add("passkeys", "auth", "/api/v1/auth/security/passkeys", "their passkeys");

        add("wallet", "wallet", "/api/v1/wallet", "wallet account and balance");
        add("balance", "wallet", "/api/v1/wallet/balance", "wallet balance only");
        add("transactions", "wallet", "/api/v1/transactions/search",
                "ledger entries with balance after each. items is the list", "type", "status", "from", "to", "q", "page", "size");
        add("transaction", "wallet", "/api/v1/transactions/{id}", "one receipt");
        add("deposits", "wallet", "/api/v1/deposits/history", "money added", "status", "provider", "fromDate", "toDate");
        add("withdrawals", "wallet", "/api/v1/disbursements/history", "money sent out", "status", "provider", "fromDate", "toDate");
        add("transfers", "wallet", "/api/v1/wallet/transfer/history", "money moved between members", "status", "direction", "fromDate", "toDate");
        add("statement", "wallet", "/api/v1/wallet/statement/export", "a statement with opening and closing balance. from is required", "from", "to");
        add("limits", "wallet", "/api/v1/wallet/limits", "sending limits");
        add("payees", "wallet", "/api/v1/wallet/payees", "saved payees");
        add("payment_requests", "wallet", "/api/v1/wallet/requests", "requests for payment");
        add("scheduled_topups", "wallet", "/api/v1/wallet/topups", "scheduled top ups");
        add("wallet_notifications", "wallet", "/api/v1/wallet/notifications", "money notifications");
        add("rates", "wallet", "/api/v1/wallet/rates", "exchange rates");
        add("payment_providers", "wallet", "/api/v1/wallet/providers", "ways to pay that are switched on");
        add("saved_cards", "wallet", "/api/v1/wallet/stripe/cards", "saved cards, last digits only");

        add("campaigns", "funding", "/api/v1/campaigns", "public campaigns", "page", "q", "type", "country", "category", "status", "sort");
        add("campaign", "funding", "/api/v1/campaigns/{id}", "one campaign");
        add("my_campaigns", "funding", "/api/v1/campaigns/mine", "campaigns they own");
        add("backed_campaigns", "funding", "/api/v1/campaigns/backed", "campaigns they gave to");
        add("campaign_documents", "funding", "/api/v1/campaigns/{id}/documents", "documents on a campaign");

        add("profile", "social", "/api/v1/profiles/{id}", "a member's social profile");
        add("feed", "social", "/api/v1/feed", "recent posts", "page", "scope");
        add("posts_of", "social", "/api/v1/users/{id}/posts", "a member's posts", "page");
        add("comments", "social", "/api/v1/posts/{id}/comments", "comments on a post", "page", "sort");
        add("bookmarks", "social", "/api/v1/bookmarks", "saved posts", "page");
        add("following", "social", "/api/v1/follows/me/following", "ids of members they follow");
        add("followers", "social", "/api/v1/follows/me/followers", "ids of their followers");
        add("reviews", "social", "/api/v1/reviews/{id}", "reviews of a member");
        add("suggested_people", "social", "/api/v1/people/suggested", "members they may follow");

        add("chats", "messenger", "/api/v1/chats", "their conversations");
        add("messages", "messenger", "/api/v1/messages/chat/{id}", "messages in one of their chats", "page", "size");
        add("search_chat", "messenger", "/api/v1/chats/{id}/search", "search inside one chat", "q");
        add("starred", "messenger", "/api/v1/starred", "starred messages");
        add("groups", "messenger", "/api/v1/groups/my-groups", "their groups");
        add("calls", "messenger", "/api/v1/calls", "call history");
        add("notifications", "messenger", "/api/v1/notifications", "chat and call notifications");
        add("blocked", "messenger", "/api/v1/blocks", "people they blocked");
    }

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_.:-]{1,80}");
    /** Fields that are never passed on to the AI provider. */
    private static final Pattern SECRET = Pattern.compile("(?i).*(password|secret|token|apikey|api_key|privatekey|hash|pepper|"
            + "idnumber|passportnumber|documentnumber|credential|pushendpoint|otp).*|pin|cvv|cvc");

    private final Map<String, RestClient> clients = new LinkedHashMap<>();

    public Services(@Value("${AUTH_SERVICE_URL:http://localhost:9101}") String auth,
                    @Value("${SOCIAL_SERVICE_URL:http://localhost:9102}") String social,
                    @Value("${MESSENGER_SERVICE_URL:http://localhost:9103}") String messenger,
                    @Value("${FUNDING_SERVICE_URL:http://localhost:9104}") String funding,
                    @Value("${WALLET_SERVICE_URL:http://localhost:9105}") String wallet) {
        clients.put("auth", client(auth));
        clients.put("social", client(social));
        clients.put("messenger", client(messenger));
        clients.put("funding", client(funding));
        clients.put("wallet", client(wallet));
    }

    private static RestClient client(String base) {
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(3)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().baseUrl(base.replaceAll("/+$", "")).requestFactory(factory).build();
    }

    public static List<String> names() {
        return new ArrayList<>(SOURCES.keySet());
    }

    /** Which privacy switch covers a thing: account, wallet, funding, social or chats. */
    public static String category(String what) {
        Source source = SOURCES.get(what);
        if (source == null) {
            return "";
        }
        return switch (source.service()) {
            case "auth" -> "account";
            case "messenger" -> "chats";
            default -> source.service();
        };
    }

    /** One line for each thing that can be read, for the assistant's instructions. */
    public static String guide(java.util.Set<String> allowed) {
        StringBuilder out = new StringBuilder();
        SOURCES.forEach((name, s) -> {
            if (!allowed.contains(category(name))) {
                return;
            }
            out.append(name).append(": ").append(s.about());
            if (s.path().contains("{id}")) {
                out.append(" (needs id)");
            }
            if (!s.params().isEmpty()) {
                out.append(" (params ").append(String.join(", ", s.params())).append(')');
            }
            out.append('\n');
        });
        return out.toString();
    }

    /**
     * What the service answers, with secret looking fields removed.
     *
     * @throws IllegalArgumentException with a message that can be shown, when the request is not one that is allowed or
     * the service will not answer it
     */
    public Object read(String token, String what, Object id, Object params) {
        Source source = SOURCES.get(what);
        if (source == null) {
            throw new IllegalArgumentException("There is nothing called " + what + " to read");
        }
        String path = source.path();
        if (path.contains("{id}")) {
            String value = id == null ? "" : id.toString();
            if (!ID.matcher(value).matches() || value.contains("..")) {
                throw new IllegalArgumentException(what + " needs a valid id");
            }
            path = path.replace("{id}", value);
        }
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath(path);
        List<Object> values = new ArrayList<>();
        if (params instanceof Map<?, ?> given) {
            for (String name : source.params()) {
                Object value = given.get(name);
                if (value != null && !value.toString().isBlank()) {
                    uri.queryParam(name, "{v" + values.size() + "}");
                    values.add(value.toString());
                }
            }
        }
        String address = uri.build().toUriString();
        try {
            Object body = clients.get(source.service()).get().uri(address, values.toArray())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve().body(Object.class);
            return clean(body);
        } catch (RestClientResponseException e) {
            throw new IllegalArgumentException("The " + source.service() + " service answered " + e.getStatusCode().value() + " for " + what);
        } catch (RestClientException e) {
            throw new IllegalArgumentException("The " + source.service() + " service could not be reached");
        }
    }

    private static Object clean(Object value) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> {
                if (!SECRET.matcher(String.valueOf(k)).matches()) {
                    out.put(String.valueOf(k), clean(v));
                }
            });
            return out;
        }
        if (value instanceof List<?> l) {
            return l.stream().limit(2000).map(Services::clean).toList();
        }
        return value;
    }

    /** The list inside an answer, however the service wraps it. */
    public static List<?> rows(Object body) {
        if (body instanceof List<?> l) {
            return l;
        }
        if (body instanceof Map<?, ?> m) {
            for (String key : List.of("data", "items", "content", "entries", "results", "messages")) {
                if (m.get(key) != null) {
                    List<?> found = rows(m.get(key));
                    if (!found.isEmpty()) {
                        return found;
                    }
                }
            }
        }
        return List.of();
    }
}
