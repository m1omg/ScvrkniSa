package io.github.m1omg.shrink.desktop.ui.components;

import io.github.m1omg.shrink.core.i18n.I18n;
import io.github.m1omg.shrink.core.model.Job;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.function.DoubleConsumer;

/** Volume from 0 to 200 % in steps of 5 %, with the value shown next to it. */
public final class VolumeSlider extends JPanel {
    private static final long serialVersionUID = 1L;

    private final JSlider slider = new JSlider(0, (int) Math.round(Job.MAX_AUDIO_VOLUME * 100), 100);
    private final JLabel value = new JLabel();
    private transient DoubleConsumer listener;
    private boolean updating;

    public VolumeSlider() {
        super(new BorderLayout(8, 0));
        setOpaque(false);
        slider.setOpaque(false);
        slider.setMinorTickSpacing(5);
        slider.setSnapToTicks(true);
        slider.getAccessibleContext().setAccessibleName(I18n.tr("advanced.volume"));
        slider.setToolTipText(I18n.tr("advanced.volume.hint"));
        // As wide as the widest value, so the slider does not move while dragging.
        value.setText(I18n.fmt().percent(200));
        Dimension widest = value.getPreferredSize();
        value.setPreferredSize(new Dimension(widest.width + 2, widest.height));
        value.setHorizontalAlignment(SwingConstants.TRAILING);
        showValue();
        slider.addChangeListener(e -> {
            showValue();
            // Only tells the listener once the person lets go of the knob.
            if (!slider.getValueIsAdjusting() && !updating && listener != null) {
                listener.accept(volume());
            }
        });
        add(slider, BorderLayout.CENTER);
        add(value, BorderLayout.EAST);
    }

    /** Called with the new volume (1.0 = unchanged) after the person changes it. */
    public void onChange(DoubleConsumer listener) {
        this.listener = listener;
    }

    public double volume() {
        return slider.getValue() / 100.0;
    }

    /** Shows a volume without telling the listener. */
    public void setVolume(double volume) {
        updating = true;
        try {
            slider.setValue((int) Math.round(volume * 100));
        } finally {
            updating = false;
        }
        showValue();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        slider.setEnabled(enabled);
        value.setEnabled(enabled);
    }

    private void showValue() {
        value.setText(I18n.fmt().percent(slider.getValue()));
    }
}
