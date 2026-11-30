// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

/**
 * Converts a payload to and from the text of one JSON object. G-Core validates size and depth
 * of the text before {@link #decode} and after {@link #encode}.
 *
 * @param <T> payload class
 */
public interface MessageCodec<T> {
    /**
     * Encodes the payload.
     *
     * @param value payload
     * @return JSON object text, for example {@code {"arena":"a1"}}
     * @throws MessageFormatException when the value cannot be encoded
     */
    String encode(T value) throws MessageFormatException;

    /**
     * Decodes a payload received from the network. The text is untrusted input.
     *
     * @param json JSON object text that passed G-Core limits
     * @return payload
     * @throws MessageFormatException when the text does not describe a valid payload
     */
    T decode(String json) throws MessageFormatException;
}
