package com.platform.storefront.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

public final class MessageBus {

    public static final String TOPIC_NAME = "events";
    public static final String SUPPLY_QUEUE = "supply";
    public static final String STOREFRONT_QUEUE = "storefront";
    public static final String NOTIFICATION_QUEUE = "notification";
    public static final String REPORT_QUEUE = "report";
    public static final String EVENT_TYPE_ATTRIBUTE = "eventType";
    public static final Duration VISIBILITY_TIMEOUT = Duration.ofSeconds(2);

    private static final Map<String, List<String>> SUBSCRIPTIONS = Map.of(
            SUPPLY_QUEUE, List.of("OrderPlaced"),
            STOREFRONT_QUEUE, List.of("ProductChanged", "ClientChanged", "OrderAccepted", "OrderRejected"),
            NOTIFICATION_QUEUE, List.of("OrderAccepted", "OrderRejected", "ReportReady"),
            REPORT_QUEUE, List.of("OrderAccepted", "ReportRequested"));
    private static final int MAX_MESSAGES_PER_RECEIVE = 10;
    private static final String DEAD_LETTER_SUFFIX = "-dlq";
    private static final int MAX_RECEIVE_COUNT = 2;

    private static final MessageBus INSTANCE = new MessageBus();

    private final SnsClient snsClient;
    private final SqsClient sqsClient;
    private final String topicArn;
    private final Map<String, String> queueUrls;

    private MessageBus() {
        snsClient = TestContainers.awsClient(SnsClient.builder());
        sqsClient = TestContainers.awsClient(SqsClient.builder());
        topicArn = snsClient.createTopic(request -> request.name(TOPIC_NAME)).topicArn();
        queueUrls = new HashMap<>();
        SUBSCRIPTIONS.forEach((queueName, eventTypes) -> {
            var deadLetterQueue = deadLetterQueue(queueName);
            queueUrls.put(deadLetterQueue, createQueue(deadLetterQueue, Map.of()));
            queueUrls.put(queueName, subscribe(queueName, eventTypes, queueArn(queueUrls.get(deadLetterQueue))));
        });
    }

    public static String deadLetterQueue(String queueName) {
        return queueName + DEAD_LETTER_SUFFIX;
    }

    public static MessageBus instance() {
        return INSTANCE;
    }

    public String topicArn() {
        return topicArn;
    }

    public void publish(String eventType, String body) {
        publish(eventType, body, Map.of());
    }

    public void publish(String eventType, String body, Map<String, String> extraAttributes) {
        var attributes = new HashMap<String, MessageAttributeValue>();
        attributes.put(EVENT_TYPE_ATTRIBUTE, stringAttribute(eventType));
        extraAttributes.forEach((name, value) -> attributes.put(name, stringAttribute(value)));
        snsClient.publish(request -> request
                .topicArn(topicArn)
                .message(body)
                .messageAttributes(attributes));
    }

    public void send(String queueName, String body) {
        sqsClient.sendMessage(request -> request.queueUrl(queueUrls.get(queueName)).messageBody(body));
    }

    public List<Message> receiveAll(String queueName) {
        var received = new ArrayList<Message>();
        var batch = receiveBatch(queueName);
        while (!batch.isEmpty()) {
            received.addAll(batch);
            batch.forEach(message -> delete(queueName, message));
            batch = receiveBatch(queueName);
        }
        return received;
    }

    public boolean isDrained(String queueName) {
        var attributes = sqsClient.getQueueAttributes(request -> request
                .queueUrl(queueUrls.get(queueName))
                .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                        QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE))
                .attributes();
        return "0".equals(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES))
                && "0".equals(attributes.get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE));
    }

    public void setMaxReceiveCount(String queueName, int maxReceiveCount) {
        var deadLetterArn = queueArn(queueUrls.get(deadLetterQueue(queueName)));
        sqsClient.setQueueAttributes(request -> request
                .queueUrl(queueUrls.get(queueName))
                .attributes(Map.of(QueueAttributeName.REDRIVE_POLICY, redrivePolicy(deadLetterArn, maxReceiveCount))));
    }

    public void resetMaxReceiveCount(String queueName) {
        setMaxReceiveCount(queueName, MAX_RECEIVE_COUNT);
    }

    public void purge(String queueName) {
        sqsClient.purgeQueue(request -> request.queueUrl(queueUrls.get(queueName)));
    }

    public void drainAll() {
        queueUrls.keySet().forEach(this::receiveAll);
    }

    private List<Message> receiveBatch(String queueName) {
        return sqsClient.receiveMessage(request -> request
                .queueUrl(queueUrls.get(queueName))
                .maxNumberOfMessages(MAX_MESSAGES_PER_RECEIVE)
                .messageAttributeNames("All")
                .waitTimeSeconds(0))
                .messages();
    }

    private void delete(String queueName, Message message) {
        sqsClient.deleteMessage(request -> request
                .queueUrl(queueUrls.get(queueName))
                .receiptHandle(message.receiptHandle()));
    }

    private String subscribe(String queueName, List<String> eventTypes, String deadLetterArn) {
        var queueUrl = createQueue(queueName, Map.of(
                QueueAttributeName.VISIBILITY_TIMEOUT, String.valueOf(VISIBILITY_TIMEOUT.toSeconds()),
                QueueAttributeName.REDRIVE_POLICY, redrivePolicy(deadLetterArn, MAX_RECEIVE_COUNT)));
        snsClient.subscribe(request -> request
                .topicArn(topicArn)
                .protocol("sqs")
                .endpoint(queueArn(queueUrl))
                .attributes(Map.of(
                        "RawMessageDelivery", "true",
                        "FilterPolicy", filterPolicy(eventTypes))));
        return queueUrl;
    }

    private String createQueue(String queueName, Map<QueueAttributeName, String> attributes) {
        return sqsClient.createQueue(request -> request.queueName(queueName).attributes(attributes)).queueUrl();
    }

    private String queueArn(String queueUrl) {
        return sqsClient.getQueueAttributes(request -> request
                .queueUrl(queueUrl)
                .attributeNames(QueueAttributeName.QUEUE_ARN))
                .attributes()
                .get(QueueAttributeName.QUEUE_ARN);
    }

    private static MessageAttributeValue stringAttribute(String value) {
        return MessageAttributeValue.builder()
                .dataType("String")
                .stringValue(value)
                .build();
    }

    private static String redrivePolicy(String deadLetterArn, int maxReceiveCount) {
        return "{\"deadLetterTargetArn\":\"%s\",\"maxReceiveCount\":%d}".formatted(deadLetterArn, maxReceiveCount);
    }

    private static String filterPolicy(List<String> eventTypes) {
        var quotedTypes = eventTypes.stream()
                .map(type -> "\"" + type + "\"")
                .collect(Collectors.joining(","));
        return "{\"" + EVENT_TYPE_ATTRIBUTE + "\":[" + quotedTypes + "]}";
    }
}
