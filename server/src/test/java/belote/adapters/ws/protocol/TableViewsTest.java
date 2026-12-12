package belote.adapters.ws.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import belote.adapters.ws.protocol.TableViews.DeclarationKind;
import belote.adapters.ws.protocol.TableViews.Declared;
import belote.adapters.ws.protocol.TableViews.DoubleAction;
import belote.adapters.ws.protocol.TableViews.Game;
import belote.adapters.ws.protocol.TableViews.PlayCardAction;
import belote.adapters.ws.protocol.TableViews.RedoubleAction;
import belote.domain.Action;
import belote.domain.Card;
import belote.domain.Contract;
import belote.domain.Declaration;
import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.PlayerView;
import belote.domain.Recent;
import belote.domain.Seat;
import belote.domain.Suit;

/** Entry 4: every player action reaches the wire, declarations included. */
class TableViewsTest {

    @Test
    void doublesRedoublesAndDeclaredCardsGoOnTheWire() {
        assertThat(TableViews.action(new Action.Double(Seat.E))).contains(new DoubleAction());
        assertThat(TableViews.action(new Action.Redouble(Seat.S))).contains(new RedoubleAction());
        assertThat(TableViews.action(new Action.PlayCard(Seat.S, Card.parse("KH"))))
                .contains(new PlayCardAction("KH", null));
        assertThat(TableViews.action(new Action.PlayCard(Seat.S, Card.parse("KH"), Declaration.BELOTE)))
                .contains(new PlayCardAction("KH", DeclarationKind.BELOTE));
        assertThat(TableViews.action(new Action.AutoPlay(Seat.S, Action.AutoPlay.Reason.TIMEOUT))).isEmpty();
    }

    @Test
    void theGameCarriesEveryDeclarationAndADeclaredLastMove() {
        Recent.Declared belote = new Recent.Declared(Seat.S, Declaration.BELOTE);
        Recent.Declared rebelote = new Recent.Declared(Seat.S, Declaration.REBELOTE);
        Action declared = new Action.PlayCard(Seat.S, Card.parse("QH"), Declaration.REBELOTE);
        Recent recent = Recent.NONE.withBelote(belote).withBelote(rebelote)
                .withLastMove(new Recent.Move(Seat.S, declared, false));
        PlayerView view = new PlayerView(Seat.N, List.of(Card.parse("7C")), Phase.PLAYING, Seat.N, Set.of(Seat.W),
                List.of(), Optional.empty(), Optional.of(new Contract(Seat.S, 100, Suit.HEARTS, Contract.Level.SIMPLE)),
                Optional.empty(), recent, List.of(belote, rebelote), GameState.Score.ZERO, List.of());

        Game game = TableViews.game(view, Map.of(), Optional.empty());

        assertThat(game.declarations()).containsExactly(
                new Declared(Messages.Seat.S, DeclarationKind.BELOTE),
                new Declared(Messages.Seat.S, DeclarationKind.REBELOTE));
        assertThat(game.recent().lastMove().action()).isEqualTo(new PlayCardAction("QH", DeclarationKind.REBELOTE));
        assertThat(game.recent().belote()).isEqualTo(new Declared(Messages.Seat.S, DeclarationKind.REBELOTE));
    }
}
