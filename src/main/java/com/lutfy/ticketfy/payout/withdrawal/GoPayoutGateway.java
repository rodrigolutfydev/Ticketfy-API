package com.lutfy.ticketfy.payout.withdrawal;

import com.lutfy.ticketfy.payout.account.PayoutDestination;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

@Component
@ConditionalOnProperty(name = "ticketfy.payout.gateway", havingValue = "go")
public class GoPayoutGateway implements PayoutGateway {

    private final RestClient client;
    private final boolean mock;

    public GoPayoutGateway(@Value("${ticketfy.payments.go-url}") String baseUrl,
                           @Value("${ticketfy.payments.internal-token}") String token,
                           @Value("${ticketfy.payout.go-mode}") String mode,
                           Environment environment) {
        if (!mode.equals("mock") && !mode.equals("cajupay") && !mode.equals("cajupay-live")) {
            throw new IllegalStateException("ticketfy.payout.go-mode must be mock, cajupay or cajupay-live");
        }
        if (environment.matchesProfiles("prod") && !mode.equals("cajupay-live")) {
            throw new IllegalStateException("The Go payout gateway in prod requires cajupay-live");
        }
        mock = mode.equals("mock");
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(25));
        client = RestClient.builder().requestFactory(factory).baseUrl(baseUrl)
                .defaultHeaders(headers -> {
                    headers.setBearerAuth(token);
                    headers.set("X-Payout-Gateway", mode);
                }).build();
    }

    @Override
    public Optional<String> lookupPixKeyHolder(PixKeyLookup lookup) {
        return switch (lookup.type()) {
            case CPF, CNPJ -> Optional.of(lookup.key());
            case EMAIL, PHONE, RANDOM -> mock ? Optional.ofNullable(lookup.requesterDocument()) : Optional.empty();
        };
    }

    @Override
    public boolean supportsDestination(PayoutDestination destination) {
        return switch (destination.pixKeyType()) {
            case CPF, CNPJ -> destination.document().equals(destination.pixKey());
            case EMAIL, PHONE, RANDOM -> mock;
        };
    }

    @Override
    public TransferResult transfer(TransferRequest request) {
        var destination = request.destination();
        var body = new GoRequest(request.amount().movePointRight(2).longValueExact(), destination.document(),
                destination.pixKeyType().name(), destination.pixKey());
        return requireResult(client.post().uri("/internal/payouts/{id}", request.payoutId())
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(TransferResult.class));
    }

    @Override
    public Optional<TransferResult> findTransfer(String idempotencyKey) {
        try {
            return Optional.of(requireResult(client.get().uri("/internal/payouts/{id}", idempotencyKey)
                    .retrieve().body(TransferResult.class)));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        }
    }

    private static TransferResult requireResult(TransferResult result) {
        if (result == null || result.status() == null
                || (result.status() == TransferStatus.COMPLETED
                    && (result.reference() == null || result.reference().isBlank()))) {
            throw new IllegalStateException("Missing payout status or transfer reference");
        }
        return result;
    }

    private record GoRequest(long amountCents, String document, String pixKeyType, String pixKey) {}
}
