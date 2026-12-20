package app.omnisonic.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import app.omnisonic.R
import app.omnisonic.style.OmnisonicTheme

/**
 * D-123 Q23: the one-time, non-blocking, dismissible editor offer presented
 * once after onboarding completes. It is an overlay card, not a dialog and not an
 * onboarding step: the screen underneath stays composed and usable. Its entry
 * opens the existing `styleEditor` hub; both actions are labelled buttons with
 * content descriptions so the offer is reachable and dismissible without a
 * gesture.
 */
@Composable
internal fun StyleOfferCard(
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = OmnisonicTheme.tokens
    val spacing = tokens.spacing
    val oneTime = stringResource(R.string.style_offer_state)
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.shapes.cornerScale.medium),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.md),
        ) {
            Column(
                modifier = Modifier.padding(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.style_offer_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.style_offer_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    val openDescription = stringResource(R.string.style_offer_open_a11y)
                    TextButton(
                        onClick = onOpen,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = openDescription
                        },
                    ) {
                        Text(stringResource(R.string.style_offer_open))
                    }
                    val dismissDescription = stringResource(R.string.style_offer_dismiss_a11y)
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics {
                            role = Role.Button
                            contentDescription = dismissDescription
                            stateDescription = oneTime
                        },
                    ) {
                        Text(stringResource(R.string.style_offer_dismiss))
                    }
                }
            }
        }
    }
}
