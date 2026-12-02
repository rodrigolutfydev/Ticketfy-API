package com.lutfy.ticketfy.payout.withdrawal;

import com.lutfy.ticketfy.payout.account.DocumentType;
import com.lutfy.ticketfy.payout.account.PayoutDestination;
import com.lutfy.ticketfy.payout.account.PixKeyType;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoPayoutGatewayTest {

    private static final UUID PAYOUT_ID = UUID.fromString("1a9978b3-f965-467f-a22b-13348441fc48");

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<String> gatewayHeader = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String responseBody = "{\"status\":\"COMPLETED\",\"reference\":\"GO-1\"}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/payouts/", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            gatewayHeader.set(exchange.getRequestHeaders().getFirst("X-Payout-Gateway"));
            path.set(exchange.getRequestURI().getPath());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            var bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void rejectsUnknownGatewayMode() {
        assertThatThrownBy(() -> gateway("wire"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must be mock, cajupay or cajupay-live");
    }

    @Test
    void requiresTheLiveModeInProduction() {
        assertThatThrownBy(() -> gateway("mock", "prod"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cajupay-live");
        assertThat(gateway("cajupay-live", "prod")).isNotNull();
    }

    @Test
    void resolvesDocumentKeysWithoutAskingTheProvider() {
        var gateway = gateway("cajupay-live");

        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.CPF, "12345678909", null)))
                .contains("12345678909");
        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.CNPJ, "11222333000181", null)))
                .contains("11222333000181");
        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.EMAIL, "ana@example.com", "12345678909")))
                .isEmpty();
        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.PHONE, "+5511999999999", null)))
                .isEmpty();
        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.RANDOM, "random-key", null)))
                .isEmpty();
    }

    @Test
    void resolvesTheHolderFromTheRequesterDocumentOnlyInMockMode() {
        var gateway = gateway("mock");

        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.EMAIL, "ana@example.com", "12345678909")))
                .contains("12345678909");
        assertThat(gateway.lookupPixKeyHolder(lookup(PixKeyType.PHONE, "+5511999999999", null)))
                .isEmpty();
    }

    @Test
    void onlyAcceptsDocumentKeysMatchingTheDocumentOutsideMockMode() {
        var gateway = gateway("cajupay-live");

        assertThat(gateway.supportsDestination(destination(PixKeyType.CPF, "12345678909", "12345678909")))
                .isTrue();
        assertThat(gateway.supportsDestination(destination(PixKeyType.CNPJ, "12345678909", "11222333000181")))
                .isFalse();
        assertThat(gateway.supportsDestination(destination(PixKeyType.EMAIL, "12345678909", "ana@example.com")))
                .isFalse();
        assertThat(gateway.supportsDestination(destination(PixKeyType.PHONE, "12345678909", "+5511999999999")))
                .isFalse();
        assertThat(gateway.supportsDestination(destination(PixKeyType.RANDOM, "12345678909", "random-key")))
                .isFalse();
        assertThat(gateway("mock").supportsDestination(
                destination(PixKeyType.EMAIL, "12345678909", "ana@example.com"))).isTrue();
    }

    @Test
    void postsTheTransferAndReturnsTheGatewayResult() {
        var gateway = gateway("cajupay");

        var result = gateway.transfer(request());

        assertThat(result.status()).isEqualTo(PayoutGateway.TransferStatus.COMPLETED);
        assertThat(result.reference()).isEqualTo("GO-1");
        assertThat(path.get()).isEqualTo("/internal/payouts/" + PAYOUT_ID);
        assertThat(authorization.get()).isEqualTo("Bearer internal-token");
        assertThat(gatewayHeader.get()).isEqualTo("cajupay");
        assertThat(body.get())
                .contains("\"amountCents\":1050")
                .contains("\"document\":\"12345678909\"")
                .contains("\"pixKeyType\":\"CPF\"")
                .contains("\"pixKey\":\"12345678909\"");
    }

    @Test
    void rejectsCompletedTransfersWithoutAReference() {
        responseBody = "{\"status\":\"COMPLETED\",\"reference\":\" \"}";

        assertThatThrownBy(() -> gateway("mock").transfer(request()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing payout status or transfer reference");
    }

    @Test
    void rejectsResponsesWithoutAStatus() {
        responseBody = "{\"reference\":\"GO-1\"}";

        assertThatThrownBy(() -> gateway("mock").transfer(request()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing payout status or transfer reference");
    }

    @Test
    void findsAnExistingTransfer() {
        var found = gateway("mock").findTransfer(PAYOUT_ID.toString());

        assertThat(found).hasValueSatisfying(result -> {
            assertThat(result.status()).isEqualTo(PayoutGateway.TransferStatus.COMPLETED);
            assertThat(result.reference()).isEqualTo("GO-1");
        });
        assertThat(path.get()).isEqualTo("/internal/payouts/" + PAYOUT_ID);
    }

    @Test
    void returnsEmptyWhenTheTransferDoesNotExist() {
        status = 404;
        responseBody = "{\"error\":\"not found\"}";

        assertThat(gateway("mock").findTransfer(PAYOUT_ID.toString())).isEmpty();
    }

    @Test
    void rejectsInvalidTransfersWhenLookingThemUp() {
        responseBody = "{\"status\":\"COMPLETED\"}";

        assertThatThrownBy(() -> gateway("mock").findTransfer(PAYOUT_ID.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing payout status or transfer reference");
    }

    private GoPayoutGateway gateway(String mode, String... profiles) {
        var environment = new MockEnvironment();
        if (profiles.length > 0) {
            environment.setActiveProfiles(profiles);
        }
        return new GoPayoutGateway(baseUrl, "internal-token", mode, environment);
    }

    private static PayoutGateway.PixKeyLookup lookup(PixKeyType type, String key, String requesterDocument) {
        return new PayoutGateway.PixKeyLookup(type, key, requesterDocument);
    }

    private static PayoutDestination destination(PixKeyType type, String document, String key) {
        return new PayoutDestination(DocumentType.CPF, document, "Ana", type, key);
    }

    private static PayoutGateway.TransferRequest request() {
        return new PayoutGateway.TransferRequest(PAYOUT_ID, PAYOUT_ID.toString(),
                new BigDecimal("10.50"), destination(PixKeyType.CPF, "12345678909", "12345678909"));
    }
}
