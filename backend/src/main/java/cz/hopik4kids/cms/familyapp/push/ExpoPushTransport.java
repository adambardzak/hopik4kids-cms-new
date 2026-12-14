package cz.hopik4kids.cms.familyapp.push;

import java.util.List;

/** Sends one batch (≤100) to Expo. Separate from the service so tests replace it (no network). */
public interface ExpoPushTransport {

    List<ExpoPushTicket> send(List<ExpoPushMessage> batch) throws Exception;
}
