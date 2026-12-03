package diplomacy.playerinterface;

import diplomacy.model.GameConfig;
import diplomacy.model.PersonalityAssignment;
import diplomacy.model.Powers;
import jade.gui.GuiEvent;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * The setup screen (Class 07; UC 03 step 1). The human chooses which power is theirs, the
 * personality of each AI power and the turn limit, then clicks Start.
 */
public class GameSetupPanel extends JPanel {
    private static final int DEFAULT_TURN_LIMIT = 20;

    private final JComboBox<String> humanPower = new JComboBox<>();
    private final JSpinner turnLimit = new JSpinner(new SpinnerNumberModel(DEFAULT_TURN_LIMIT, 1, 200, 1));
    private final Map<String, JComboBox<String>> personalities = new LinkedHashMap<>();
    private final Map<String, JLabel> roles = new LinkedHashMap<>();
    private final JLabel error = new JLabel(" ");
    private final JButton start = new JButton("Start game");
    private final boolean hasPersonalities;

    public GameSetupPanel(final GameWindow window, List<String> personalityNames) {
        hasPersonalities = !personalityNames.isEmpty();
        setLayout(new GridBagLayout());
        setBackground(Palette.BOARD);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 6, 4, 6);
        // A little slack on every cell, so no label or list is cut short on a scaled display.
        c.ipadx = 16;

        JLabel title = new JLabel("A Diplomacy-Style Negotiation Game");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        form.add(title, c);

        c.gridy++;
        JLabel intro = new JLabel("<html><div style='width:520px'>Six powers compete for the 45 territories of a "
            + "freshly generated map. You play one of them; the other five are autonomous agents, each with its "
            + "own personality. There are no dice: negotiate, then give every unit one order. A power wins by "
            + "controlling more than half of the supply centres, or by holding the most when the turn limit is "
            + "reached.</div></html>");
        intro.setForeground(Palette.INK);
        form.add(intro, c);

        c.gridy++;
        c.gridwidth = 1;
        c.insets = new Insets(18, 6, 4, 6);
        form.add(bold("Your power"), c);
        c.gridx = 1;
        humanPower.setPrototypeDisplayValue("A long personality name");
        for (String name : Powers.names()) {
            humanPower.addItem(name);
        }
        form.add(humanPower, c);

        c.gridx = 0;
        c.gridy++;
        c.insets = new Insets(4, 6, 4, 6);
        form.add(bold("Turn limit"), c);
        c.gridx = 1;
        form.add(turnLimit, c);

        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 3;
        c.insets = new Insets(18, 6, 4, 6);
        form.add(bold("Personalities of the other powers"), c);
        c.gridwidth = 1;
        c.insets = new Insets(3, 6, 3, 6);

        int next = 0;
        for (String name : Powers.names()) {
            c.gridy++;
            c.gridx = 0;
            JLabel label = new JLabel("<html><font color='" + Palette.hex(Palette.of(Powers.create(name, false)))
                + "'>&#9632;</font> " + name + "</html>");
            form.add(label, c);

            c.gridx = 1;
            JComboBox<String> choice = new JComboBox<>();
            choice.setPrototypeDisplayValue("A long personality name");
            for (String personality : personalityNames) {
                choice.addItem(personality);
            }
            if (!personalityNames.isEmpty()) {
                // A different personality for each power to begin with, so a default game is varied.
                choice.setSelectedIndex(next++ % personalityNames.size());
            }
            personalities.put(name, choice);
            form.add(choice, c);

            c.gridx = 2;
            JLabel role = new JLabel(" ");
            role.setForeground(Palette.MUTED);
            roles.put(name, role);
            form.add(role, c);
        }

        c.gridy++;
        c.gridx = 0;
        c.gridwidth = 3;
        c.insets = new Insets(18, 6, 4, 6);
        start.setFont(start.getFont().deriveFont(Font.BOLD, 15f));
        form.add(start, c);

        c.gridy++;
        c.insets = new Insets(4, 6, 4, 6);
        error.setForeground(Palette.BAD);
        form.add(error, c);

        form.setBorder(BorderFactory.createEmptyBorder(20, 30, 20, 30));
        add(form, new GridBagConstraints());

        humanPower.addActionListener(e -> markHuman());
        markHuman();
        if (personalityNames.isEmpty()) {
            start.setEnabled(false);
            showError("No personality profiles were found. Start the game from the folder that holds "
                + "personalities.json.");
        }
        start.addActionListener(e -> {
            setBusy(true);
            GuiEvent event = new GuiEvent(this, GameWindow.CONFIGURE);
            event.addParameter(readConfig());
            window.postEvent(event);
        });
    }

    /** The configuration as the human has set it. */
    public GameConfig readConfig() {
        String human = (String) humanPower.getSelectedItem();
        List<PersonalityAssignment> assignments = new ArrayList<>();
        for (Map.Entry<String, JComboBox<String>> entry : personalities.entrySet()) {
            if (!entry.getKey().equals(human)) {
                assignments.add(new PersonalityAssignment(entry.getKey(), (String) entry.getValue().getSelectedItem()));
            }
        }
        return new GameConfig(Powers.COUNT, human, assignments, (Integer) turnLimit.getValue());
    }

    /** Shows why the game could not be started; the human stays on this screen. */
    public void showError(String reason) {
        error.setText(reason == null || reason.isEmpty() ? " "
            : "<html><div style='width:520px'>" + Describe.html(reason) + "</div></html>");
        setBusy(false);
    }

    /** Greys the screen out while the Game Master is setting the game up. */
    void setBusy(boolean busy) {
        start.setEnabled(!busy && hasPersonalities);
        start.setText(busy ? "Starting..." : "Start game");
        humanPower.setEnabled(!busy);
        turnLimit.setEnabled(!busy);
        if (busy) {
            error.setText(" ");
            for (JComboBox<String> choice : personalities.values()) {
                choice.setEnabled(false);
            }
        } else {
            markHuman();
        }
    }

    private void markHuman() {
        String human = (String) humanPower.getSelectedItem();
        for (Map.Entry<String, JComboBox<String>> entry : personalities.entrySet()) {
            boolean isHuman = entry.getKey().equals(human);
            entry.getValue().setEnabled(!isHuman);
            roles.get(entry.getKey()).setText(isHuman ? "played by you" : " ");
        }
    }

    private static JLabel bold(String text) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setForeground(Color.DARK_GRAY);
        return label;
    }
}
