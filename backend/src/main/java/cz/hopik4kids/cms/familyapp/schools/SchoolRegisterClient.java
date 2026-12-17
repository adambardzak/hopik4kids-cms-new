package cz.hopik4kids.cms.familyapp.schools;

import cz.hopik4kids.cms.familyapp.domain.SchoolKind;

import java.io.IOException;

/** Downloads the register's CSV export of teaching places for one kind of school. Mocked in tests. */
public interface SchoolRegisterClient {

    byte[] exportPlaces(SchoolKind kind) throws IOException, InterruptedException;
}
