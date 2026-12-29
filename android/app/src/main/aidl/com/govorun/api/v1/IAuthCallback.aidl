package com.govorun.api.v1;

/**
 * Delivers the outcome of an authorization dialog without a second client
 * round-trip: the client that asked for access is told grant/deny as soon as
 * the user answers, and can continue immediately.
 */
oneway interface IAuthCallback {
    /**
     * @param nonce the same nonce the service handed to the dialog; lets the
     *     client match the result to its pending request.
     * @param granted true when the user approved the request.
     * @param code RecognitionApi authorization status the service observed:
     *     0 (AUTHORIZATION_REQUIRED) or 1 (AUTHORIZATION_GRANTED).
     */
    void onAuthResult(String nonce, boolean granted, int code);
}
