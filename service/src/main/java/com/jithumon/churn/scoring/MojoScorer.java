package com.jithumon.churn.scoring;

import hex.genmodel.MojoModel;
import hex.genmodel.easy.EasyPredictModelWrapper;
import hex.genmodel.easy.RowData;
import hex.genmodel.easy.exception.PredictException;
import hex.genmodel.easy.prediction.BinomialModelPrediction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Framework-free wrapper around an H2O MOJO. Spring wires it up, but it has no
 * Spring dependency, so it can be unit-tested and benchmarked on its own.
 *
 * <p>{@link EasyPredictModelWrapper} is thread-safe for prediction, so one instance
 * is shared across request threads.
 */
public final class MojoScorer {

    private final EasyPredictModelWrapper model;
    private final String modelId;
    private final String positiveClass;
    private final int positiveIndex;

    private MojoScorer(EasyPredictModelWrapper model, String modelId, String positiveClass) {
        this.model = model;
        this.modelId = modelId;
        this.positiveClass = positiveClass;
        this.positiveIndex = indexOf(model.getResponseDomainValues(), positiveClass);
    }

    public static MojoScorer load(Path mojoZip, String positiveClass) throws IOException {
        if (!Files.isRegularFile(mojoZip)) {
            throw new IOException("MOJO not found at " + mojoZip.toAbsolutePath());
        }
        MojoModel mojo = MojoModel.load(mojoZip.toString());
        EasyPredictModelWrapper.Config config = new EasyPredictModelWrapper.Config()
                .setModel(mojo)
                // Unseen categorical levels (e.g. a new channel) score as missing
                // instead of failing the request; the affected fields are reported back.
                .setConvertUnknownCategoricalLevelsToNa(true)
                .setConvertInvalidNumbersToNa(true);
        return new MojoScorer(new EasyPredictModelWrapper(config), mojo.getUUID(), positiveClass);
    }

    /** Scores one row. Keys are column names; numbers may be any {@link Number}. */
    public Score score(Map<String, ?> features) throws PredictException {
        RowData row = new RowData();
        features.forEach((name, value) -> {
            if (value == null) {
                return;
            }
            row.put(name, value instanceof Number n ? (Object) n.doubleValue() : value.toString());
        });
        BinomialModelPrediction p = model.predictBinomial(row);
        return new Score(p.classProbabilities[positiveIndex], p.label, unknownLevels(features));
    }

    public List<Score> scoreAll(List<? extends Map<String, ?>> rows) throws PredictException {
        List<Score> out = new ArrayList<>(rows.size());
        for (Map<String, ?> r : rows) {
            out.add(score(r));
        }
        return out;
    }

    /** Categorical inputs whose value the model never saw in training (scored as missing). */
    private List<String> unknownLevels(Map<String, ?> features) {
        List<String> unknown = new ArrayList<>();
        String[] names = model.m.getNames();
        for (int i = 0; i < model.m.nfeatures(); i++) {
            String[] domain = model.m.getDomainValues(i);
            Object value = features.get(names[i]);
            if (domain != null && value != null && indexOrMinus(domain, value.toString()) < 0) {
                unknown.add(names[i]);
            }
        }
        return unknown;
    }

    public String[] featureNames() {
        String[] names = model.m.getNames();
        String[] features = new String[model.m.nfeatures()];
        System.arraycopy(names, 0, features, 0, features.length);
        return features;
    }

    public String modelId() {
        return modelId;
    }

    public String positiveClass() {
        return positiveClass;
    }

    public String modelCategory() {
        return model.getModelCategory().name();
    }

    private static int indexOrMinus(String[] domain, String value) {
        for (int i = 0; i < domain.length; i++) {
            if (domain[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    private static int indexOf(String[] domain, String value) {
        int i = indexOrMinus(domain, value);
        if (i < 0) {
            throw new IllegalArgumentException("Positive class '" + value + "' not in response domain");
        }
        return i;
    }

    /**
     * @param probability       P(positive class)
     * @param h2oLabel          label H2O picks with its own max-F1 threshold
     * @param unknownCategories categorical inputs with a level unseen in training
     */
    public record Score(double probability, String h2oLabel, List<String> unknownCategories) {
    }
}
