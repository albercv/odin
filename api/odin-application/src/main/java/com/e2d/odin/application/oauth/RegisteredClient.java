package com.e2d.odin.application.oauth;

import java.util.List;

public record RegisteredClient(String clientId, List<String> redirectUris) {
}
