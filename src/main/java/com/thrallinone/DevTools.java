package com.thrallinone;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import javax.inject.Inject;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;

/**
 * The sidebar's Dev Tools box, shown only in RuneLite's developer mode
 * (./gradlew run), never to players: a preview button per reminder, Keep
 * Showing, Simulate Thrall with Skip to Warning, and Update Notes. Built on
 * the Swing thread; the buttons' actions go to the client thread.
 */
class DevTools
{
	private final ClientThread clientThread;
	private final Client client;
	private final ThrallInOneConfig config;
	private final ThrallReminders reminders;
	private final UpdateNotifier updateNotifier;
	private final SimulatedThrall simulated;

	@Inject
	DevTools(ClientThread clientThread, Client client, ThrallInOneConfig config, ThrallReminders reminders,
		UpdateNotifier updateNotifier, SimulatedThrall simulated)
	{
		this.clientThread = clientThread;
		this.client = client;
		this.config = config;
		this.reminders = reminders;
		this.updateNotifier = updateNotifier;
		this.simulated = simulated;
	}

	/**
	 * The box's buttons. Keep Showing starts on and Simulate Thrall off, each
	 * time this is built (each plugin start), so the buttons tell the truth.
	 *
	 * @param showNotes brings the panel's update notes up to date, on the Swing thread
	 */
	JPanel content(Runnable showNotes)
	{
		JPanel content = new JPanel(new BorderLayout(0, 4));
		content.setOpaque(false);
		content.add(previewButtons(), BorderLayout.CENTER);

		JPanel below = new JPanel(new GridLayout(0, 1, 0, 4));
		below.setOpaque(false);
		below.add(keepShowing());
		below.add(simulation());
		below.add(updateNotes(showNotes));
		content.add(below, BorderLayout.SOUTH);
		return content;
	}

	private JPanel previewButtons()
	{
		JPanel buttons = new JPanel(new GridLayout(0, 2, 4, 4));
		buttons.setOpaque(false);
		for (PreviewReminder reminder : PreviewReminder.values())
		{
			JButton button = button(reminder.getName(), "Show " + reminder.getShows()
				+ ", whatever your reminder settings: until Keep Showing is turned off, or for "
				+ ThrallReminders.PREVIEW_MILLIS / 1000 + " seconds without it");
			button.addActionListener(e -> clientThread.invoke(() -> reminders.preview(reminder)));
			buttons.add(button);
		}
		return buttons;
	}

	/** Full width: a switch for the buttons above, so a preview can be resized without pressing it again. */
	private JToggleButton keepShowing()
	{
		// On from the start: testing nearly always wants it.
		JToggleButton keep = new JToggleButton("Keep Showing", true);
		reminders.keepPreview(true);
		keep.setFocusPainted(false);
		keep.setToolTipText("Keep the preview up until this is turned off, instead of for "
			+ ThrallReminders.PREVIEW_MILLIS / 1000 + " seconds");
		keep.addActionListener(e -> reminders.keepPreview(keep.isSelected()));
		return keep;
	}

	/** A pretend countdown above your character, for the Timer settings ({@link SimulatedThrall}). */
	private JPanel simulation()
	{
		simulated.stop();
		JToggleButton simulate = new JToggleButton("Simulate Thrall", false);
		simulate.setFocusPainted(false);
		simulate.setToolTipText("Show the timer above your character, counting down from 59s and starting again, while"
			+ " no thrall of yours is out. Nothing else treats it as a thrall");
		simulate.addActionListener(e ->
		{
			boolean on = simulate.isSelected();
			clientThread.invoke(() ->
			{
				if (on)
				{
					simulated.start(client.getTickCount());
				}
				else
				{
					simulated.stop();
				}
			});
		});

		JButton skip = button("Skip to Warning", "Put the simulated timer " + SimulatedThrall.LEAD_SECONDS
			+ " seconds before Warn At, so it turns the Warning Color soon. Starts Simulate Thrall if it's off");
		skip.addActionListener(e ->
		{
			simulate.setSelected(true);
			clientThread.invoke(() -> simulated.skipToWarning(client.getTickCount(), config.timerWarnSeconds()));
		});

		JPanel row = new JPanel(new GridLayout(1, 2, 4, 0));
		row.setOpaque(false);
		row.add(simulate);
		row.add(skip);
		return row;
	}

	/** Full width: it isn't one of the reminders. */
	private JButton updateNotes(Runnable showNotes)
	{
		JButton notes = button("Update Notes", "Show the newest update notes at the top of this panel, and their"
			+ " chat line if you're logged in (unless Show Update Notes is off)");
		notes.addActionListener(e -> clientThread.invoke(() ->
		{
			updateNotifier.showLatestForTesting();
			SwingUtilities.invokeLater(showNotes);
		}));
		return notes;
	}

	private static JButton button(String text, String tooltip)
	{
		JButton button = new JButton(text);
		button.setFocusPainted(false);
		button.setToolTipText(tooltip);
		return button;
	}
}
