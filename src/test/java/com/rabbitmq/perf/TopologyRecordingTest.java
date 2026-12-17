// Copyright (c) 2026 Broadcom. All Rights Reserved.
// The term "Broadcom" refers to Broadcom Inc. and/or its subsidiaries.
//
// This software, the RabbitMQ Java client library, is triple-licensed under the
// Mozilla Public License 2.0 ("MPL"), the GNU General Public License version 2
// ("GPL") and the Apache License version 2 ("ASL"). For the MPL, please see
// LICENSE-MPL-RabbitMQ. For the GPL, please see LICENSE-GPL2.  For the ASL,
// please see LICENSE-APACHE2.
//
// This software is distributed on an "AS IS" basis, WITHOUT WARRANTY OF ANY KIND,
// either express or implied. See the LICENSE file for specific language governing
// rights and limitations of this software.
//
// If you have any questions regarding licensing, please contact us at
// info@rabbitmq.com.
package com.rabbitmq.perf;

import static java.util.Collections.emptyMap;
import static java.util.Collections.singletonList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.impl.AMQImpl;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class TopologyRecordingTest {

  TopologyRecording parent;
  Connection connection;
  Channel channel;

  @BeforeEach
  void init() throws IOException {
    parent = new TopologyRecording(false, false);
    connection = mock(Connection.class);
    channel = mock(Channel.class);
    when(connection.createChannel()).thenReturn(channel);
    when(channel.getConnection()).thenReturn(connection);
    when(channel.queueDeclare(anyString(), anyBoolean(), anyBoolean(), anyBoolean(), anyMap()))
        .thenAnswer(invocation -> new AMQImpl.Queue.DeclareOk(invocation.getArgument(0), 0, 0));
  }

  @Test
  void subRecordingShouldContainQueueBindingAndExchangeRecordedInChildren() throws Exception {
    // the exchange is declared by the first configuration connection only,
    // queues and bindings are spread across configuration connections
    TopologyRecording firstConfiguration = parent.child();
    TopologyRecording secondConfiguration = parent.child();
    firstConfiguration.recordExchange("direct", "direct");
    firstConfiguration.recordQueue("q1", true, false, true, emptyMap(), false);
    firstConfiguration.recordBinding("q1", "direct", "q1");
    secondConfiguration.recordQueue("q2", true, false, true, emptyMap(), false);
    secondConfiguration.recordBinding("q2", "direct", "q2");

    TopologyRecording subRecording = parent.subRecording(singletonList("q2"));

    assertThat(subRecording.queue("q2")).isSameAs(secondConfiguration.queue("q2"));
    assertThat(subRecording.queue("q1")).isNull();
    assertThat(subRecording.exchange("direct")).isSameAs(firstConfiguration.exchange("direct"));

    subRecording.recover(connection);

    verify(channel, times(1)).queueDeclare("q2", true, false, true, emptyMap());
    verify(channel, times(1)).exchangeDeclare("direct", "direct", true);
    verify(channel, times(1)).queueBind("q2", "direct", "q2");
    verify(channel, never()).queueBind(eq("q1"), anyString(), anyString());
  }

  @Test
  void severalSubRecordingsOnSameQueueShouldNotDuplicateBindings() throws Exception {
    TopologyRecording configuration = parent.child();
    configuration.recordExchange("direct", "direct");
    configuration.recordQueue("q1", true, false, true, emptyMap(), false);
    configuration.recordBinding("q1", "direct", "q1");

    parent.subRecording(singletonList("q1"));
    TopologyRecording secondSubRecording = parent.subRecording(singletonList("q1"));

    secondSubRecording.recover(connection);

    verify(channel, times(1)).queueBind("q1", "direct", "q1");
  }

  @Test
  void subRecordingShouldSkipExchangeNotRecorded() throws Exception {
    // e.g. pre-declared exchange
    TopologyRecording configuration = parent.child();
    configuration.recordQueue("q1", true, false, true, emptyMap(), false);
    configuration.recordBinding("q1", "direct", "q1");

    TopologyRecording subRecording = parent.subRecording(singletonList("q1"));

    assertThat(subRecording.exchange("direct")).isNull();
    subRecording.recover(connection);
    verify(channel, never()).exchangeDeclare(anyString(), anyString(), anyBoolean());
    verify(channel, times(1)).queueBind("q1", "direct", "q1");
  }

  @Test
  void subRecordingShouldFailIfQueueIsNotRecorded() {
    assertThatThrownBy(() -> parent.subRecording(singletonList("q1")))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
