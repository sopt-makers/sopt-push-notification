package com.sopt.push.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sopt.push.config.EnvConfig;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.ssm.SsmClient;
import software.amazon.awssdk.services.ssm.model.GetParameterRequest;
import software.amazon.awssdk.services.ssm.model.GetParameterResponse;
import software.amazon.awssdk.services.ssm.model.ParameterNotFoundException;

@ExtendWith(MockitoExtension.class)
class WebHookApiKeyProviderTest {

  private static final String PARAMETER = "/sopt/push/test/webhook-api-key";

  @Mock private SsmClient ssmClient;
  @Mock private EnvConfig envConfig;

  @Test
  @SuppressWarnings("unchecked")
  @DisplayName("SecureString을 복호화해 읽고, 한 번 읽은 값은 다시 쓴다")
  void loadsDecryptedKeyOnce() {
    when(envConfig.getWebhookApiKeyParameter()).thenReturn(PARAMETER);
    when(ssmClient.getParameter(anyRequest())).thenReturn(response("test-key\n"));
    WebHookApiKeyProvider provider = new WebHookApiKeyProvider(ssmClient, envConfig);

    assertEquals(Optional.of("test-key"), provider.find());
    assertEquals(Optional.of("test-key"), provider.find());

    ArgumentCaptor<Consumer<GetParameterRequest.Builder>> captor =
        ArgumentCaptor.forClass(Consumer.class);
    verify(ssmClient).getParameter(captor.capture());
    GetParameterRequest.Builder builder = GetParameterRequest.builder();
    captor.getValue().accept(builder);
    assertEquals(PARAMETER, builder.build().name());
    assertTrue(builder.build().withDecryption());
  }

  @Test
  @DisplayName("파라미터가 없거나 값이 비어 있으면 빈 값을 주고, 다음 호출에서 다시 읽는다")
  void retriesAfterFailure() {
    when(envConfig.getWebhookApiKeyParameter()).thenReturn(PARAMETER);
    when(ssmClient.getParameter(anyRequest()))
        .thenThrow(ParameterNotFoundException.builder().message("not found").build())
        .thenReturn(response(" "))
        .thenReturn(response("test-key"));
    WebHookApiKeyProvider provider = new WebHookApiKeyProvider(ssmClient, envConfig);

    assertTrue(provider.find().isEmpty());
    assertTrue(provider.find().isEmpty());
    assertEquals(Optional.of("test-key"), provider.find());
    verify(ssmClient, times(3)).getParameter(anyRequest());
  }

  @Test
  @DisplayName("파라미터 이름을 설정하지 않으면 SSM을 부르지 않는다")
  void skipsWhenParameterNotConfigured() {
    assertTrue(new WebHookApiKeyProvider(ssmClient, envConfig).find().isEmpty());
    verifyNoInteractions(ssmClient);
  }

  private static Consumer<GetParameterRequest.Builder> anyRequest() {
    return any();
  }

  private static GetParameterResponse response(String value) {
    return GetParameterResponse.builder().parameter(parameter -> parameter.value(value)).build();
  }
}
